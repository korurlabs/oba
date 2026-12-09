import { PlanReviewState } from "@/features/plans/schemas";

import {
  AgentRunKind,
  AgentRunState,
  PLAN_RUN_CAP,
  PLAN_RUN_CAP_WINDOW_HOURS,
  type AgentPlanResponse,
  type AgentRunQueueResponse,
  type AgentRunResponse,
  type AgentWorkResponse,
  type RoutineFireStatus,
} from "../schemas";

/**
 * How long after a plan decision the page waits for the run it queues. The
 * server queues that run after the decision's answer, so the read right after
 * it may not show the run yet; a decision that queues nothing (the plan run
 * cap) ends the wait when this window ends.
 */
export const DECISION_RUN_WAIT_MS = 2 * 60 * 1000;

// A queued or running run has not ended yet, so it can still be cancelled and it
// keeps the ticket busy: the server allows one such run per ticket.
const OPEN_RUN_STATES: readonly AgentRunState[] = [AgentRunState.QUEUED, AgentRunState.RUNNING];
// The ends a person may want to run again. A SUCCEEDED run did its work, so it
// is not in the list.
const RETRYABLE_RUN_STATES: readonly AgentRunState[] = [
  AgentRunState.FAILED,
  AgentRunState.TIMED_OUT,
  AgentRunState.CANCELLED,
];
const HOUR_MS = 60 * 60 * 1000;
// What the routine's last answer means for a queued run. The server fires a
// failed or rate-limited run again on its own, so those read as a pause.
const FIRE_STATUS_TEXT: Record<RoutineFireStatus, string> = {
  FIRED: "Fired; its session has not started yet.",
  RATE_LIMITED: "Rate-limited by the routine; fired again after a wait.",
  FAILED: "The last fire failed; fired again after a wait.",
  UNAUTHORIZED: "The routine refused the fire.",
};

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
  // The first match is the only one, because the server never lets a ticket
  // have two open runs.
  return work.runs.find(isOpenRun);
}

/** Runs newest first, by creation time. */
export function runsNewestFirst(runs: readonly AgentRunResponse[]): AgentRunResponse[] {
  // Sorts a copy: the runs belong to the query cache, which every reader of
  // the same answer shares, so sorting them in place would change it for all.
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
  // Every version belongs to the ticket's one AGENT plan, so any version that
  // names it will do. The newest is asked first, and a version that names no
  // plan is passed over instead of ending the search.
  return plansNewestFirst(plans).find((plan) => plan.planId)?.planId ?? null;
}

/** The newest plan version while its review is open. */
export function waitingPlan(plans: readonly AgentPlanResponse[]): AgentPlanResponse | undefined {
  // Only the newest version can wait for a review: the server sends a review
  // state on the newest version only, and null on every older one, because a
  // new version replaces the one before it.
  const newest = plansNewestFirst(plans)[0];
  return newest?.reviewState === PlanReviewState.OPEN ? newest : undefined;
}

/** True when Retry fits: no run is open and the newest run ended without success. */
export function canRetry(work: AgentWorkResponse): boolean {
  // A retry queues a run, and the server refuses a second open run on a ticket.
  if (openRun(work)) return false;
  // The server retries only the ticket's newest run, so an older failure that
  // a later run already followed offers nothing to retry.
  const newest = runsNewestFirst(work.runs)[0];
  return newest !== undefined && RETRYABLE_RUN_STATES.includes(newest.state);
}

/** PLAN runs created in the cap window before `now`. */
export function planRunsInWindow(runs: readonly AgentRunResponse[], now: number): number {
  const since = now - PLAN_RUN_CAP_WINDOW_HOURS * HOUR_MS;
  // The cap limits plan runs only, so build runs are left out. The strict
  // "after" matches the server's count, so a run exactly at the window's start
  // no longer counts.
  return runs.filter((run) => run.kind === AgentRunKind.PLAN && Date.parse(run.createdAt) > since)
    .length;
}

/**
 * Why Start is not offered, in the order the server checks; null when Start
 * fits. The server stays the authority, and its refusal shows next to Start.
 */
export function startBlock(work: AgentWorkResponse, now: number): StartBlock | null {
  // An approved plan is built, not planned again, so Start stays closed even
  // after the open run ends. The server checks this first, and so does the page.
  if (work.plans.some((plan) => plan.reviewState === PlanReviewState.APPROVED)) {
    return "planApproved";
  }
  // A start queues a run, and the server allows one open run per ticket.
  if (openRun(work)) return "runOpen";
  // The cap comes last: it only matters when nothing else stops the start.
  if (planRunsInWindow(work.runs, now) >= PLAN_RUN_CAP) return "capReached";
  return null;
}

/**
 * Why a queued run has not started, as one sentence. The text is the state at
 * the time of the read, and avoids "waiting", which in Kaya means a session
 * waits for a person.
 */
export function queueReasonText(queue: AgentRunQueueResponse): string {
  // A build held for another ticket stays queued until that ticket's work
  // ends, so the hold explains the queue before any fire does. The key is
  // gone only when the other ticket's row is.
  if (queue.waitingForTicketId || queue.waitingForTicketKey) {
    return queue.waitingForTicketKey
      ? `Held for ${queue.waitingForTicketKey}, which changes the same files.`
      : "Held for another ticket that changes the same files.";
  }
  // The latest answer comes next; the server clears it while a fire is in
  // flight and after a refused fire was reset.
  if (queue.fireStatus) return FIRE_STATUS_TEXT[queue.fireStatus];
  if (queue.fireCount > 0) {
    return queue.fireCount === 1
      ? "Fired once so far; the next fire is pending."
      : `Fired ${queue.fireCount} times so far; the next fire is pending.`;
  }
  // The server does not say why it has not fired, so the likeliest reason is
  // named without claiming it.
  return "Not fired yet: its agent may be at its limit of open runs or fires.";
}

/**
 * True while the run a plan decision queues has not shown yet: the newest
 * version was approved or sent back less than {@link DECISION_RUN_WAIT_MS}
 * before `now`, no run is open, and no run was created since the decision.
 */
export function awaitsDecisionRun(work: AgentWorkResponse, now: number): boolean {
  const newest = plansNewestFirst(work.plans)[0];
  // Without a decision on the newest version no run is coming. With an open run
  // the queued run already shows, so there is nothing left to wait for.
  if (!newest?.decidedAt || openRun(work)) return false;
  const decidedAt = Date.parse(newest.decidedAt);
  // A decision at the plan run cap queues no run at all, so the wait ends when
  // its window ends instead of reading the work again for ever.
  if (now - decidedAt > DECISION_RUN_WAIT_MS) return false;
  // A run created at or after the decision is the one it queued, so the wait is
  // over; "at" keeps a run that the server stored in the same millisecond.
  return !work.runs.some((run) => Date.parse(run.createdAt) >= decidedAt);
}

/** Only an https link opens: the URLs come from GitHub and the agent's session. */
export function safeHttpsUrl(url: string | null | undefined): string | null {
  // Anything else, such as a `javascript:` or a plain http link, gets no link
  // at all rather than a link that runs code or leaves the encrypted web.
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
  // The recording in Kaya wins once it exists, so a reader stays in Kaya. The
  // id is encoded, so it stays one path segment whatever characters it holds.
  if (run.kayaSessionId) {
    return { href: `/sessions/${encodeURIComponent(run.kayaSessionId)}`, inKaya: true };
  }
  // Until Kaya holds the recording, the session on the web is the only place
  // to see the run, and only over https.
  const url = safeHttpsUrl(run.sessionUrl);
  return url === null ? null : { href: url, inKaya: false };
}
