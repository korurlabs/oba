import type {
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

/**
 * A plan version that is not the newest. Only the newest carries the plan's
 * review state, which reads as it reads in Plans.
 */
export const EARLIER_PLAN_BADGE: { label: string; variant: BadgeVariant } = {
  label: "Superseded",
  variant: "muted",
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

/**
 * The ticket's page in Kazan, under `kazanOrigin`. Kazan finds a ticket by its
 * key, which is encoded so it stays one path segment.
 */
export function kazanTicketUrl(kazanOrigin: string, key: string): string {
  return `${kazanOrigin}/ticket/${encodeURIComponent(key)}`;
}
