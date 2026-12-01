import { describeError } from "@/lib/api/error-text";
import { KayaApiError } from "@/lib/api/errors";

import { AGENT_RUN_ERROR_CODES, type AgentRunErrorName } from "../schemas";

/** The words for each refusal of the agent run endpoints. */
const ERROR_TEXTS: Readonly<Record<AgentRunErrorName, string>> = {
  agentRefused: "An agent cannot start, retry, cancel or send a review; only a person can.",
  organizationRoleRefused: "You need the Member role in the organization for this.",
  boardRoleRefused: "You need the Member role on the ticket's board for this.",
  notBoardMember: "You are not a member of the ticket's board.",
  boardNotFound: "The board of this ticket does not exist.",
  ticketNotFound: "This ticket is not on the board.",
  tooManyRequests: "Too many agent runs for now. Try again later.",
  runOpen:
    "This ticket already has a queued or running agent run. Wait for it to end or cancel it first.",
  runNotRunning: "This run already ended.",
  nothingToRetry: "There is no failed, timed-out or cancelled run to retry, or the ticket is done.",
  notHeld: "No run is held on the pull request any more. Someone may have released it.",
  notFireable:
    "The agent cannot be started: it has no active owner or no routine. Fix the agent, then retry.",
  heldAgain:
    "The pull request has a new head that changes agent configuration, so the run stays held. Check the new paths.",
  ticketNotTodo: "Not started: the ticket is not in TODO.",
  planApproved:
    "The plan is approved, so no new plan run starts. Use Retry when the build failed.",
  fixCapReached: "The agent has used all its review fix runs for this pull request.",
  ticketDone: "The ticket is done, so the agent does not work on it any more.",
  heldOnOtherHead:
    "The run is held on another head than the page showed, or it was held after the page loaded, so the send did not release it. The page now shows the held head and the agent configuration paths that hold it: read them, then send again.",
  reviewSentMeanwhile:
    "Another send queued a fix run with this pull request's review while the comments were read, so some of them may already be sent. The page now shows the current list: check it, then send again.",
  heldDuringRetry:
    "The run was held while the retry waited, because the pull request changes agent configuration or its files could not be read, so the retry did not release it. The page now shows the held head and the agent configuration paths that hold it: read them, then release the run.",
  agentNotStartable: "The agent is not assigned to the ticket, or it can no longer start.",
  commentsNotCounting:
    "Some comments no longer count toward a fix. The page now shows the current list.",
  runNotFound: "This run no longer exists.",
  noPullRequest: "The ticket has no open pull request.",
  githubNotConnected:
    "GitHub is not connected for this organization, so the review cannot be sent.",
};

/** Each known code to its words. */
const CODE_TEXTS: ReadonlyMap<string, string> = new Map(
  (Object.entries(AGENT_RUN_ERROR_CODES) as [AgentRunErrorName, string][]).map(
    ([name, code]: [AgentRunErrorName, string]) => [code, ERROR_TEXTS[name]]
  )
);

/**
 * The words for a failed request. They follow the error code, never the HTTP
 * status alone: one status carries several refusals, such as 404 for a
 * missing pull request and for a missing GitHub connection. A code this page
 * does not know reads as every other refusal in Kaya reads.
 */
export function agentRunErrorText(error: unknown): string {
  if (error instanceof KayaApiError && error.code !== null) {
    const text = CODE_TEXTS.get(error.code);
    if (text !== undefined) return text;
  }
  return describeError(error);
}
