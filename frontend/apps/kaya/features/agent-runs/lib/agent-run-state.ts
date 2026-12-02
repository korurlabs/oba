import { PlanReviewState } from "@/features/plans/schemas";

import {
  AgentRunKind,
  AgentRunState,
  PLAN_RUN_CAP,
  PLAN_RUN_CAP_WINDOW_HOURS,
  type AgentPlanResponse,
  type AgentPullRequestResponse,
  type AgentReviewCommentResponse,
  type AgentReviewSendCommentRequest,
  type AgentReviewSendRequest,
  type AgentReviewSendResponse,
  type AgentRunResponse,
  type AgentWorkResponse,
} from "../schemas";

/**
 * How long after a plan decision the page waits for the run it queues. The
 * server queues that run after the decision's answer, so the read right after
 * it may not show the run yet; a decision that queues nothing (the plan run
 * cap) ends the wait when this window ends.
 */
export const DECISION_RUN_WAIT_MS = 2 * 60 * 1000;

const OPEN_RUN_STATES: readonly AgentRunState[] = [AgentRunState.QUEUED, AgentRunState.RUNNING];
const RETRYABLE_RUN_STATES: readonly AgentRunState[] = [
  AgentRunState.FAILED,
  AgentRunState.TIMED_OUT,
  AgentRunState.CANCELLED,
];
const HOUR_MS = 60 * 60 * 1000;

/**
 * Why Start is not offered; null when it is. The ticket's status lives in
 * Kazan, so a ticket that left TODO shows only as the server's refusal.
 */
export type StartBlock = "runOpen" | "planApproved" | "capReached";

/** A queued or running run can still be cancelled; one ended run cannot. */
export function isOpenRun(run: Pick<AgentRunResponse, "state">): boolean {
  return OPEN_RUN_STATES.includes(run.state);
}

/** The ticket's queued or running run; the server allows at most one. */
export function openRun(work: AgentWorkResponse): AgentRunResponse | undefined {
  return work.runs.find(isOpenRun);
}

/** Runs newest first, by creation time. */
export function runsNewestFirst(runs: readonly AgentRunResponse[]): AgentRunResponse[] {
  return [...runs].sort((a, b) => Date.parse(b.createdAt) - Date.parse(a.createdAt));
}

/** Plan versions newest first. */
export function plansNewestFirst(plans: readonly AgentPlanResponse[]): AgentPlanResponse[] {
  return [...plans].sort((a, b) => b.versionNumber - a.versionNumber);
}

/**
 * The Kaya plan the ticket's versions belong to, where a person approves the
 * newest version or requests changes; null while the server names none.
 */
export function kayaPlanId(plans: readonly AgentPlanResponse[]): string | null {
  return plansNewestFirst(plans).find((plan) => plan.planId)?.planId ?? null;
}

/** The newest plan version while its review is open. */
export function waitingPlan(plans: readonly AgentPlanResponse[]): AgentPlanResponse | undefined {
  const newest = plansNewestFirst(plans)[0];
  return newest?.reviewState === PlanReviewState.OPEN ? newest : undefined;
}

/**
 * True when Retry fits: no run is open and the newest run ended without
 * success. A held fix run is released by Retry as well; see {@link isHeld}.
 */
export function canRetry(work: AgentWorkResponse): boolean {
  if (openRun(work)) return false;
  const newest = runsNewestFirst(work.runs)[0];
  return newest !== undefined && RETRYABLE_RUN_STATES.includes(newest.state);
}

/** True when a fix run waits for a person because the head changes agent configuration. */
export function isHeld(work: AgentWorkResponse): boolean {
  return !!work.pullRequest?.heldRunKind;
}

/** PLAN runs created in the cap window before `now`. */
export function planRunsInWindow(runs: readonly AgentRunResponse[], now: number): number {
  const since = now - PLAN_RUN_CAP_WINDOW_HOURS * HOUR_MS;
  return runs.filter((run) => run.kind === AgentRunKind.PLAN && Date.parse(run.createdAt) > since)
    .length;
}

/**
 * Why Start is not offered, in the order the server checks; null when Start
 * fits. The server stays the authority, and its refusal shows next to Start.
 */
export function startBlock(work: AgentWorkResponse, now: number): StartBlock | null {
  if (work.plans.some((plan) => plan.reviewState === PlanReviewState.APPROVED)) {
    return "planApproved";
  }
  if (openRun(work)) return "runOpen";
  if (planRunsInWindow(work.runs, now) >= PLAN_RUN_CAP) return "capReached";
  return null;
}

/**
 * True while the run a plan decision queues has not shown yet: the newest
 * version was approved or sent back less than {@link DECISION_RUN_WAIT_MS}
 * before `now`, no run is open, and no run was created since the decision.
 */
export function awaitsDecisionRun(work: AgentWorkResponse, now: number): boolean {
  const newest = plansNewestFirst(work.plans)[0];
  if (!newest?.decidedAt || openRun(work)) return false;
  const decidedAt = Date.parse(newest.decidedAt);
  if (now - decidedAt > DECISION_RUN_WAIT_MS) return false;
  return !work.runs.some((run) => Date.parse(run.createdAt) >= decidedAt);
}

/**
 * The words for a sent review: the FIX run is queued, or it waits for the
 * open run to end when the server answered 202 with `fixPending`.
 */
export function reviewSentText(response: AgentReviewSendResponse | null | undefined): string {
  return response?.fixPending
    ? "Review sent. The agent fixes it when the current run ends."
    : "Review sent to the agent.";
}

/**
 * The identity of a review comment on the page and in a send: its kind and
 * its id together, because each GitHub list it comes from (reviews, diff
 * comments, conversation comments) has ids of its own.
 */
export function reviewCommentKey(comment: AgentReviewSendCommentRequest): string {
  return `${comment.kind}:${comment.id}`;
}

/**
 * The body of "send review", built from the same read of the pull request
 * the send dialog shows. A send releases a held run only on the head it
 * names, so it names the held head of that read while a run is held, and
 * null otherwise: a run held on another head, or held after that read, then
 * stays held instead of being released on paths the reader never saw.
 */
export function reviewSendRequest(
  comments: readonly AgentReviewSendCommentRequest[],
  pullRequest: Pick<AgentPullRequestResponse, "heldRunKind" | "heldHeadSha">
): AgentReviewSendRequest {
  return {
    comments: [...comments],
    heldHeadSha: pullRequest.heldRunKind ? (pullRequest.heldHeadSha ?? null) : null,
  };
}

/**
 * The comments that touch agent configuration first, so the reader sees what
 * would steer the agent itself before anything else; the order within each
 * group stays as the server gave it.
 */
export function agentConfigCommentsFirst(
  comments: readonly AgentReviewCommentResponse[],
  agentConfigPaths: ReadonlySet<string>
): AgentReviewCommentResponse[] {
  const touches = (comment: AgentReviewCommentResponse) =>
    !!comment.path && agentConfigPaths.has(comment.path);
  return [...comments.filter(touches), ...comments.filter((comment) => !touches(comment))];
}

/** Only an https link opens: the URLs come from GitHub and the agent's session. */
export function safeHttpsUrl(url: string | null | undefined): string | null {
  return url && /^https:\/\//.test(url) ? url : null;
}

/** Where a run's session opens: its page in Kaya, or its session on the web. */
export type RunSessionLink = { href: string; inKaya: boolean };

/**
 * Where a run's session opens. Once Kaya holds the recording of the run's
 * session, its session page in Kaya opens, keyed by the Claude Code session id
 * like every session page; until then the session on the web opens, over https
 * only. A run without either has no link.
 */
export function runSessionLink(
  run: Pick<AgentRunResponse, "kayaSessionId"> & Partial<Pick<AgentRunResponse, "sessionUrl">>
): RunSessionLink | null {
  if (run.kayaSessionId) {
    return { href: `/sessions/${encodeURIComponent(run.kayaSessionId)}`, inKaya: true };
  }
  const url = safeHttpsUrl(run.sessionUrl);
  return url === null ? null : { href: url, inKaya: false };
}
