import type { useTranslations } from "next-intl";

import type { BadgeState } from "@/components/common";
import { humanize } from "@/lib/claude-plan";

import type { FlowTone } from "../lib/agent-flow-status";
import {
  AgentRunKind,
  AgentRunState,
  type AgentPullRequestCiState,
  type AgentPullRequestResponse,
  type AgentRunResponse,
} from "../schemas";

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
 * The badge color of each flow tone, taken from the session states so a
 * working agent reads like a running session and a ticket that needs a person
 * like a session that waits for one. Waiting on a review or the checks is
 * nobody's fault, so it stays muted.
 */
export const FLOW_TONE_STATES: Readonly<Record<FlowTone, BadgeState>> = {
  working: "running",
  waiting: "pending",
  needsPerson: "waiting",
  stopped: "failed",
  done: "done",
};

/**
 * A run's state in words. A plan run that succeeded submitted a plan and a
 * build run that succeeded opened a pull request; "Succeeded" would read as
 * "the ticket is done", so those two say what they produced.
 */
export function runStateLabel(
  t: AgentRunsTranslator,
  run: Pick<AgentRunResponse, "kind" | "state">
): string {
  if (run.state === AgentRunState.SUCCEEDED) {
    if (run.kind === AgentRunKind.PLAN) return t("succeeded.PLAN");
    if (run.kind === AgentRunKind.BUILD) return t("succeeded.BUILD");
  }
  return t(`state.${run.state}`);
}

/** The reason codes the server itself writes on a run, each with a sentence in `agentRuns.failureReasons`. */
const SERVER_FAILURE_REASONS = [
  "CANCELLED_BY_USER",
  "TICKET_DONE",
  "TICKET_DELETED",
  "TICKET_CLOSED",
  "AGENT_UNASSIGNED",
  "FIRE_UNAUTHORIZED",
  "FIRE_SKIPPED",
  "FIRE_LOST",
  "DEADLINE_PASSED",
  "PULL_REQUEST_CLOSED",
  "WORKFLOW_NOT_PUBLISHED",
] as const;
type ServerFailureReason = (typeof SERVER_FAILURE_REASONS)[number];

function isServerFailureReason(code: string): code is ServerFailureReason {
  return (SERVER_FAILURE_REASONS as readonly string[]).includes(code);
}

/**
 * Why a run ended without success, as a sentence. The server's own codes have
 * their own words; an agent writes its own upper-case code, which reads as
 * words ("VERIFICATION_FAILED" gives "Verification failed"); any other text is
 * shown as the agent wrote it.
 */
export function failureReasonText(t: AgentRunsTranslator, reason: string): string {
  if (isServerFailureReason(reason)) return t(`failureReasons.${reason}`);
  if (/^[A-Z][A-Z0-9_]*$/.test(reason)) return `${humanize(reason.toLowerCase())}.`;
  return reason;
}

/**
 * A pull request as "oba #12", from its GitHub URL; "#12" when the URL has no
 * repository part. Null for a URL that names no pull request number.
 */
export function pullRequestLabel(url: string): string | null {
  const match = /\/([^/]+)\/pull\/(\d+)\/?$/.exec(url);
  if (match) return `${match[1]} #${match[2]}`;
  const number = /\/(\d+)\/?$/.exec(url)?.[1];
  return number === undefined ? null : `#${number}`;
}

/** The repository page of a pull request's GitHub URL, as `https://github.com/owner/repo`; null otherwise. */
export function repositoryUrlOf(pullRequestUrl: string | null): string | null {
  if (pullRequestUrl === null) return null;
  return /^(https:\/\/[^/]+\/[^/]+\/[^/]+)\/pull\/\d+\/?$/.exec(pullRequestUrl)?.[1] ?? null;
}

/**
 * A commit's page on GitHub, in the repository of a pull request's GitHub
 * URL; null when the URL names no repository or the SHA is not hexadecimal,
 * so no other text reaches the link.
 */
export function commitUrlOf(pullRequestUrl: string | null, sha: string): string | null {
  const repositoryUrl = repositoryUrlOf(pullRequestUrl);
  if (repositoryUrl === null || !/^[0-9a-f]{7,64}$/i.test(sha)) return null;
  return `${repositoryUrl}/commit/${sha}`;
}

/**
 * Where Skills' last merge conflict report stands: on the pull request's
 * current head, on an earlier head (a push came in since, which may or may
 * not have resolved it), or never made.
 */
export function pullRequestConflict(
  pullRequest: Pick<AgentPullRequestResponse, "headSha" | "conflictHeadSha">
): "head" | "earlier" | null {
  if (!pullRequest.conflictHeadSha) return null;
  return pullRequest.headSha?.toLowerCase() === pullRequest.conflictHeadSha.toLowerCase()
    ? "head"
    : "earlier";
}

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
