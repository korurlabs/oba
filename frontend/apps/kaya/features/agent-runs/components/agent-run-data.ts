import type { useTranslations } from "next-intl";

import type { AgentPullRequestCiState, AgentRunResponse, AgentRunState } from "../schemas";

type BadgeVariant = "muted" | "warning" | "success" | "error" | "info" | "secondary" | "outline";

/** The translator of the agent run texts, for code outside a component. */
export type AgentRunsTranslator = ReturnType<typeof useTranslations<"agentRuns">>;

export const RUN_STATE_VARIANTS: Readonly<Record<AgentRunState, BadgeVariant>> = {
  QUEUED: "muted",
  RUNNING: "info",
  SUCCEEDED: "success",
  FAILED: "error",
  TIMED_OUT: "error",
  CANCELLED: "outline",
};

export const CI_VARIANTS: Readonly<Record<AgentPullRequestCiState, BadgeVariant>> = {
  PENDING: "info",
  GREEN: "success",
  RED: "error",
  NONE: "muted",
};

/**
 * The name of a run's agent as the server sent it with the run, so every
 * reader sees it whatever agents they may start; a short form of the agent's
 * user id when the agent is gone and the server has no name.
 */
export function runAgentName(
  t: AgentRunsTranslator,
  run: Pick<AgentRunResponse, "agentUserId" | "agentName">
): string {
  return run.agentName ?? t("agentName", { id: run.agentUserId.slice(0, 8) });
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
