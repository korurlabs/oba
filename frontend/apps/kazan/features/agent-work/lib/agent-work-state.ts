import {
  AgentPlanState,
  AgentRunKind,
  AgentRunState,
  PLAN_RUN_CAP,
  PLAN_RUN_CAP_WINDOW_HOURS,
  type AgentPlanResponse,
  type AgentReviewCommentResponse,
  type AgentRunResponse,
  type AgentWorkResponse,
} from "../schemas";

const OPEN_RUN_STATES: readonly AgentRunState[] = [AgentRunState.QUEUED, AgentRunState.RUNNING];
const RETRYABLE_RUN_STATES: readonly AgentRunState[] = [
  AgentRunState.FAILED,
  AgentRunState.TIMED_OUT,
  AgentRunState.CANCELLED,
];
const HOUR_MS = 60 * 60 * 1000;

/** Why Start is not offered; null when it is. */
export type StartBlock = "notTodo" | "runOpen" | "planApproved" | "capReached";

/** A queued or running run can still be cancelled; one ended run cannot. */
export function isOpenRun(run: AgentRunResponse): boolean {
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
 * The plan version a decision may be taken on: the newest version, only
 * while it is PROPOSED. An older PROPOSED version is never decidable,
 * because a newer one replaced what the agent proposes.
 */
export function decidablePlan(plans: readonly AgentPlanResponse[]): AgentPlanResponse | undefined {
  const newest = plansNewestFirst(plans)[0];
  return newest?.state === AgentPlanState.PROPOSED ? newest : undefined;
}

/**
 * True when Retry fits: no run is open and the newest run ended without
 * success. A held fix run is released by Retry as well; see {@link isHeld}.
 */
export function canRetry(work: AgentWorkResponse): boolean {
  if (openRun(work)) return false;
  const newest = runsNewestFirst(work.runs)[0];
  return !!newest && RETRYABLE_RUN_STATES.includes(newest.state);
}

/** True when a fix run waits for a person because the head changes agent configuration. */
export function isHeld(work: AgentWorkResponse): boolean {
  return !!work.pullRequest?.heldRunKind;
}

/** PLAN runs created in the cap window before `now`. */
export function planRunsInWindow(runs: readonly AgentRunResponse[], now: number): number {
  const since = now - PLAN_RUN_CAP_WINDOW_HOURS * HOUR_MS;
  return runs.filter((run) => run.kind === AgentRunKind.PLAN && Date.parse(run.createdAt) > since).length;
}

/**
 * Why Start is not offered on a ticket with status `ticketStatus`, in the
 * order the server checks; null when Start fits. The server stays the
 * authority, and its refusal shows next to Start.
 */
export function startBlock(work: AgentWorkResponse, ticketStatus: string, now: number): StartBlock | null {
  if (ticketStatus !== "TODO") return "notTodo";
  if (openRun(work)) return "runOpen";
  if (work.plans.some((plan) => plan.state === AgentPlanState.APPROVED)) return "planApproved";
  if (planRunsInWindow(work.runs, now) >= PLAN_RUN_CAP) return "capReached";
  return null;
}

/**
 * The comments that touch agent configuration first, so the reader sees what
 * would steer the agent itself before anything else; the order within each
 * group stays as the server gave it.
 */
export function agentConfigCommentsFirst(
  comments: readonly AgentReviewCommentResponse[],
  agentConfigPaths: ReadonlySet<string>,
): AgentReviewCommentResponse[] {
  const touches = (comment: AgentReviewCommentResponse) => !!comment.path && agentConfigPaths.has(comment.path);
  return [...comments.filter(touches), ...comments.filter((comment) => !touches(comment))];
}
