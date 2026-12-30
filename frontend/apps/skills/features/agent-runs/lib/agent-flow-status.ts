import { PlanReviewState } from "@/features/plans/schemas";

import {
  AgentPullRequestCiState,
  AgentPullRequestState,
  AgentRunKind,
  AgentRunState,
  type AgentPlanResponse,
  type AgentRunResponse,
  type AgentWorkResponse,
} from "../schemas";
import {
  awaitsDecisionRun,
  openRun,
  plansNewestFirst,
  runsNewestFirst,
  startBlock,
} from "./agent-run-state";

/**
 * The steps an agent ticket goes through, in order: the agent plans, the plan
 * is reviewed, the agent builds it and opens a pull request, the pull request
 * is reviewed (fix runs answer comments and failed checks), and it merges.
 */
export const FLOW_STEPS = ["plan", "planReview", "build", "pullRequestReview", "merged"] as const;
export type FlowStep = (typeof FLOW_STEPS)[number];

/**
 * How the current step stands, from the reader's side: the agent works, the
 * ticket waits on someone else (a review, the checks), a person has to act,
 * the work stopped, or it is done.
 */
export type FlowTone = "working" | "waiting" | "needsPerson" | "stopped" | "done";

/** The sentence that says why the ticket stands where it does; a key of `agentRuns.flow.reason`. */
export type FlowReason =
  | "notStarted"
  | "queued"
  | "running"
  | "runWaiting"
  | "runFailed"
  | "runTimedOut"
  | "runCancelled"
  | "decisionRun"
  | "planReview"
  | "changesRequested"
  | "changesRequestedCap"
  | "planApproved"
  | "planClosed"
  | "noPullRequest"
  | "checksRunning"
  | "checksFailed"
  | "pushLimit"
  | "pullRequestReview"
  | "pullRequestClosed"
  | "merged";

export type FlowStatus = {
  step: FlowStep;
  tone: FlowTone;
  reason: FlowReason;
  /** The run the sentence is about: the open run, or the newest run that ended without success. */
  run: AgentRunResponse | null;
  /** The newest plan version; null before the first plan. */
  version: number | null;
};

/** The step a run of this kind belongs to; fix runs answer the pull request's review and checks. */
export function stepOfKind(kind: AgentRunKind): FlowStep {
  if (kind === AgentRunKind.PLAN) return "plan";
  if (kind === AgentRunKind.BUILD) return "build";
  return "pullRequestReview";
}

const ENDED_REASONS: Readonly<Partial<Record<AgentRunState, FlowReason>>> = {
  [AgentRunState.FAILED]: "runFailed",
  [AgentRunState.TIMED_OUT]: "runTimedOut",
  [AgentRunState.CANCELLED]: "runCancelled",
};

/**
 * Where the ticket's agent work stands and why it waits, from what the ticket
 * page already reads: its runs, its plan versions and its pull request. The
 * checks go from the latest news to the oldest, so a merged pull request or an
 * open run speaks before an older plan decision does. What the server does not
 * send (who was asked to review, why a pull request is held) is not guessed.
 */
export function flowStatus(work: AgentWorkResponse, now: number): FlowStatus {
  const newestRun = runsNewestFirst(work.runs)[0];
  const newestPlan: AgentPlanResponse | undefined = plansNewestFirst(work.plans)[0];
  const version = newestPlan?.versionNumber ?? null;
  const pullRequest = work.pullRequest ?? null;
  const status = (
    step: FlowStep,
    tone: FlowTone,
    reason: FlowReason,
    run: AgentRunResponse | null = null
  ): FlowStatus => ({ step, tone, reason, run, version });

  function planStatus(): FlowStatus {
    switch (newestPlan?.reviewState) {
      case PlanReviewState.OPEN:
        return status("planReview", "waiting", "planReview");
      case PlanReviewState.CHANGES_REQUESTED:
        // The decision queues a new plan run, unless the plan run cap stops it.
        return status(
          "plan",
          "needsPerson",
          startBlock(work, now) === "capReached" ? "changesRequestedCap" : "changesRequested"
        );
      case PlanReviewState.APPROVED:
        return status("build", "needsPerson", "planApproved");
      case PlanReviewState.CLOSED:
        return status("plan", "stopped", "planClosed");
      default:
        return status("plan", "waiting", "notStarted");
    }
  }

  function pullRequestStatus(): FlowStatus {
    if (pullRequest === null) return status("build", "needsPerson", "noPullRequest");
    if (pullRequest.state === AgentPullRequestState.CLOSED) {
      return status("pullRequestReview", "stopped", "pullRequestClosed");
    }
    // The push that reaches the limit hands the ticket back to a person, so
    // the limit speaks before the checks do.
    if (pullRequest.fixRunsUsed >= pullRequest.maxFixRuns) {
      return status("pullRequestReview", "needsPerson", "pushLimit");
    }
    if (pullRequest.ciState === AgentPullRequestCiState.RED) {
      return status("pullRequestReview", "waiting", "checksFailed");
    }
    if (pullRequest.ciState === AgentPullRequestCiState.PENDING) {
      return status("pullRequestReview", "waiting", "checksRunning");
    }
    return status("pullRequestReview", "waiting", "pullRequestReview");
  }

  // A merge ends the agent's work, whatever ran before it.
  if (pullRequest?.state === AgentPullRequestState.MERGED)
    return status("merged", "done", "merged");

  // The server allows one open run per ticket, and it is the newest news.
  const open = openRun(work);
  if (open) {
    const step = stepOfKind(open.kind);
    if (open.state === AgentRunState.QUEUED) return status(step, "waiting", "queued", open);
    // A running session that waits for a reply stops until a person answers it.
    if (open.waiting) return status(step, "needsPerson", "runWaiting", open);
    return status(step, "working", "running", open);
  }

  // A decision queues the next run a moment after it is saved, so the gap
  // between the two reads as the server at work, not as a stop.
  if (awaitsDecisionRun(work, now)) {
    const step = newestPlan?.reviewState === PlanReviewState.APPROVED ? "build" : "plan";
    return status(step, "working", "decisionRun");
  }

  if (newestRun === undefined) {
    return newestPlan === undefined ? status("plan", "waiting", "notStarted") : planStatus();
  }

  // A run that ended without success stops the flow until a person retries it,
  // unless the plan moved after the run started: a plan run can submit its plan
  // and then fail, and that plan still waits for review (a retry would replace
  // it), or a decision came after the run and moved the ticket on.
  const endedReason = ENDED_REASONS[newestRun.state];
  const planAfterRun =
    newestPlan !== undefined &&
    Date.parse(newestPlan.decidedAt ?? newestPlan.createdAt) >= Date.parse(newestRun.createdAt);
  if (endedReason !== undefined && !planAfterRun) {
    return status(stepOfKind(newestRun.kind), "stopped", endedReason, newestRun);
  }

  // After a plan run the plan's review decides the next step. After a build or
  // fix run the pull request does; a pull request from an earlier round does
  // not, which is why the newest run's kind chooses.
  if (newestRun.kind === AgentRunKind.PLAN || planAfterRun) return planStatus();
  return pullRequestStatus();
}

/**
 * The latest moment Skills knows something happened on the ticket: a run
 * queued, started or ended, or a plan proposed or decided. Null without any.
 */
export function lastChangeAt(work: AgentWorkResponse): string | null {
  const moments: string[] = [];
  for (const run of work.runs) moments.push(run.finishedAt ?? run.startedAt ?? run.createdAt);
  for (const plan of work.plans) moments.push(plan.decidedAt ?? plan.createdAt);
  let latest: string | null = null;
  for (const moment of moments) {
    if (latest === null || Date.parse(moment) > Date.parse(latest)) latest = moment;
  }
  return latest;
}

/**
 * The span a run took, or has taken so far while it runs; null before it
 * started. The ends are ISO instants, so the caller formats them.
 */
export function runSpan(
  run: Pick<AgentRunResponse, "state" | "startedAt" | "finishedAt">,
  now: number
): { from: string; to: string; running: boolean } | null {
  if (!run.startedAt) return null;
  if (run.finishedAt) return { from: run.startedAt, to: run.finishedAt, running: false };
  if (run.state !== AgentRunState.RUNNING) return null;
  return { from: run.startedAt, to: new Date(now).toISOString(), running: true };
}

/** The plan version a build or fix run works from, found by its id among the ticket's versions. */
export function runPlanVersion(
  run: Pick<AgentRunResponse, "planId">,
  plans: readonly AgentPlanResponse[]
): AgentPlanResponse | undefined {
  if (!run.planId) return undefined;
  return plans.find((plan) => plan.id === run.planId);
}

/** The anchor of one plan version's card on the ticket page. */
export function planVersionAnchor(versionNumber: number): string {
  return `plan-version-${versionNumber}`;
}
