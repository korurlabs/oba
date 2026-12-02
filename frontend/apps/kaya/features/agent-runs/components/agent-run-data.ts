import type {
  AgentPlanState,
  AgentPullRequestCiState,
  AgentPullRequestState,
  AgentRunKind,
  AgentRunResponse,
  AgentRunState,
} from "../schemas";

type BadgeVariant = "muted" | "warning" | "success" | "error" | "info" | "secondary" | "outline";

export const RUN_KIND_LABELS: Readonly<Record<AgentRunKind, string>> = {
  PLAN: "Plan",
  BUILD: "Build",
  FIX: "Review fix",
  CI_FIX: "CI fix",
};

export const RUN_STATE_BADGES: Readonly<
  Record<AgentRunState, { label: string; variant: BadgeVariant }>
> = {
  QUEUED: { label: "Queued", variant: "muted" },
  RUNNING: { label: "Running", variant: "info" },
  SUCCEEDED: { label: "Succeeded", variant: "success" },
  FAILED: { label: "Failed", variant: "error" },
  TIMED_OUT: { label: "Timed out", variant: "error" },
  CANCELLED: { label: "Cancelled", variant: "outline" },
};

export const PLAN_STATE_BADGES: Readonly<
  Record<AgentPlanState, { label: string; variant: BadgeVariant }>
> = {
  PROPOSED: { label: "Waiting for approval", variant: "info" },
  APPROVED: { label: "Approved", variant: "success" },
  REJECTED: { label: "Changes requested", variant: "warning" },
  SUPERSEDED: { label: "Superseded", variant: "muted" },
};

export const PULL_REQUEST_STATE_LABELS: Readonly<Record<AgentPullRequestState, string>> = {
  OPEN: "Open",
  MERGED: "Merged",
  CLOSED: "Closed",
};

export const CI_BADGES: Readonly<
  Record<AgentPullRequestCiState, { label: string; variant: BadgeVariant }>
> = {
  PENDING: { label: "CI running", variant: "info" },
  GREEN: { label: "CI passed", variant: "success" },
  RED: { label: "CI failed", variant: "error" },
  NONE: { label: "No CI", variant: "muted" },
};

/**
 * The name of a run's agent as the server sent it with the run, so every
 * reader sees it whatever agents they may start; a short form of the agent's
 * user id when the agent is gone and the server has no name.
 */
export function runAgentName(run: Pick<AgentRunResponse, "agentUserId" | "agentName">): string {
  return run.agentName ?? `Agent ${run.agentUserId.slice(0, 8)}`;
}

/** The AGENT plans in the plan list, for when the server names no plan of the ticket. */
export const AGENT_PLANS_HREF = "/plans?kind=AGENT&reviewState=ALL";

/** The page of one ticket's agent runs. */
export function ticketRunsHref(boardId: string, ticketId: string): string {
  return `/runs/boards/${encodeURIComponent(boardId)}/tickets/${encodeURIComponent(ticketId)}`;
}
