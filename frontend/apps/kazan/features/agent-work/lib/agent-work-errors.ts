import { isApiError } from "@oba/shared/api/axios";
import { agentRefusalMessageKey } from "@/lib/agent-member";
import { AGENT_WORK_ERROR_CODES } from "../schemas";

/** The request whose failure is shown. */
export type AgentWorkAction = "load" | "decide" | "start" | "retry" | "cancel" | "sendReview";

/**
 * The words for a failure: a key under `agentWork.errors`, or, for an agent
 * refusal, a key under `kazan` (`agentKey`). Null for any other failure,
 * which the panel shows with the server's own message.
 */
export type AgentWorkErrorMessage = { key: string } | { agentKey: string };

/** Codes whose words do not depend on the action. */
const FIXED_KEYS: ReadonlyMap<string, string> = new Map([
  [AGENT_WORK_ERROR_CODES.tooManyRequests, "tooManyRequests"],
  [AGENT_WORK_ERROR_CODES.runOpen, "runOpen"],
  [AGENT_WORK_ERROR_CODES.runNotRunning, "runNotRunning"],
  [AGENT_WORK_ERROR_CODES.nothingToRetry, "nothingToRetry"],
  [AGENT_WORK_ERROR_CODES.notHeld, "notHeld"],
  [AGENT_WORK_ERROR_CODES.notFireable, "notFireable"],
  [AGENT_WORK_ERROR_CODES.heldAgain, "heldAgain"],
  [AGENT_WORK_ERROR_CODES.agentNotStartable, "agentNotStartable"],
  [AGENT_WORK_ERROR_CODES.runNotFound, "runNotFound"],
]);

/**
 * Words per HTTP status for the refusals whose codes the panel does not know
 * by name, such as a decision on a version that is no longer the newest.
 */
const STATUS_KEYS: Partial<Record<AgentWorkAction, Partial<Record<number, string>>>> = {
  decide: { 403: "notApprover", 409: "planNotLatest", 422: "commentRequired" },
  start: { 409: "startConflict", 422: "agentNotStartable" },
  sendReview: { 404: "noPullRequest", 409: "fixCapReached", 422: "commentsNotCounting" },
};

/**
 * The words for a failed `action`, or null when only the server's message
 * fits. A known code wins over its HTTP status, so a 409 of an open run reads
 * "open run" on every action.
 */
export function agentWorkErrorMessage(error: unknown, action: AgentWorkAction): AgentWorkErrorMessage | null {
  if (!isApiError(error)) return null;
  const agentKey = agentRefusalMessageKey(error);
  if (agentKey) return { agentKey };
  if (error.code === AGENT_WORK_ERROR_CODES.roleRefused) {
    return { key: action === "decide" ? "errors.notApprover" : "errors.roleRefused" };
  }
  const fixed = error.code ? FIXED_KEYS.get(error.code) : undefined;
  if (fixed) return { key: `errors.${fixed}` };
  const byStatus = error.status === undefined ? undefined : STATUS_KEYS[action]?.[error.status];
  if (byStatus) return { key: `errors.${byStatus}` };
  if (error.status === 403) return { key: "errors.roleRefused" };
  return null;
}
