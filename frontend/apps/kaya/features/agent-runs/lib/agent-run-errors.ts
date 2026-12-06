import { describeError } from "@/lib/api/error-text";
import { KayaApiError } from "@/lib/api/errors";

import { AGENT_RUN_ERROR_CODES, type AgentRunErrorName } from "../schemas";

/** The words for each refusal of the agent run endpoints. */
const ERROR_TEXTS: Readonly<Record<AgentRunErrorName, string>> = {
  agentRefused: "An agent cannot start, retry or cancel a run; only a person can.",
  notAdminOrAgentOwner:
    "Only an admin or owner of the organization, or the agent's owner, may see or act on this agent work.",
  ticketNotFound: "Kaya does not know this ticket on this board.",
  tooManyRequests: "Too many agent runs for now. Try again later.",
  runOpen:
    "This ticket already has a queued or running agent run. Wait for it to end or cancel it first.",
  runNotRunning: "This run already ended.",
  nothingToRetry: "There is no failed, timed-out or cancelled run to retry, or the ticket is done.",
  ticketNotTodo: "Not started: the ticket is not in TODO.",
  planApproved: "The plan is approved, so no new plan run starts. Use Retry when the build failed.",
  agentNotStartable: "The agent is not assigned to the ticket, or it can no longer start.",
  runNotFound: "This run no longer exists.",
};

/** Each known code to its words. */
const CODE_TEXTS: ReadonlyMap<string, string> = new Map(
  (Object.entries(AGENT_RUN_ERROR_CODES) as [AgentRunErrorName, string][]).map(
    ([name, code]: [AgentRunErrorName, string]) => [code, ERROR_TEXTS[name]]
  )
);

/**
 * The words for a failed request. They follow the error code, never the HTTP
 * status alone: one status carries several refusals, such as 409 for an
 * open run and for a ticket outside TODO. A code this page does not know
 * reads as every other refusal in Kaya reads.
 */
export function agentRunErrorText(error: unknown): string {
  if (error instanceof KayaApiError && error.code !== null) {
    const text = CODE_TEXTS.get(error.code);
    if (text !== undefined) return text;
  }
  return describeError(error);
}
