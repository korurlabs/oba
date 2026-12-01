import { isApiError } from "@oba/shared/api/axios";
import { agentRefusalMessageKey } from "@/lib/agent-member";
import { AGENT_WORK_ERROR_CODES } from "../schemas";

/** The request whose failure is shown. */
export type AgentWorkAction = "load" | "decide" | "start" | "retry" | "cancel" | "sendReview";

/**
 * The words for a failure: a key under `agentWork`, or, for an agent
 * refusal, a key under `kazan` (`agentKey`). Null for any other failure,
 * which the panel shows with the server's own message.
 */
export type AgentWorkErrorMessage = { key: string } | { agentKey: string };

/** Each known code to the name of its words under `agentWork.errors`. */
const CODE_KEYS: ReadonlyMap<string, string> = new Map(
  Object.entries(AGENT_WORK_ERROR_CODES)
    .filter(([name]) => name !== "agentRefused")
    .map(([name, code]) => [code, name]),
);

/**
 * The words for a failed `action`, or null when only the server's message
 * fits. The words follow the error code, never the HTTP status alone: one
 * status carries several refusals, such as 404 for a missing pull request and
 * for a missing GitHub connection.
 */
export function agentWorkErrorMessage(error: unknown, action: AgentWorkAction): AgentWorkErrorMessage | null {
  if (!isApiError(error)) return null;
  const agentKey = agentRefusalMessageKey(error);
  if (agentKey) return { agentKey };
  // A decision needs an approver's organization role, every other write MEMBER.
  if (action === "decide" && error.code === AGENT_WORK_ERROR_CODES.organizationRoleRefused) {
    return { key: "errors.notApprover" };
  }
  const name = error.code ? CODE_KEYS.get(error.code) : undefined;
  return name ? { key: `errors.${name}` } : null;
}
