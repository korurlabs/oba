import { isApiError } from "@oba/shared/api/axios";
import {
  PULL_REQUEST_APPROVAL_ERROR_CODES,
  PULL_REQUEST_APPROVAL_ERROR_VALUES,
  PullRequestApprovalRefusalSchema,
  SHORT_SHA_LENGTH,
  type PullRequestApprovalRefusal,
} from "../schemas";

/** A key under `pullRequestApprovals.errors`. */
export type PullRequestApprovalErrorKey =
  | "refused"
  | "agentRefused"
  | "roleRefused"
  | "headMoved"
  | "approvalInProgress"
  | "alreadyApproved"
  | "commitWithoutLogin"
  | "commitsIncomplete"
  | "repositoryNotListed"
  | "notConnected"
  | "pullRequestNotFound"
  | "approvalsAppNotConfigured"
  | "unreachable"
  | "unconfirmed"
  | "credentialsRefused"
  | "rateLimited";

/**
 * The words for a failed read or approval: a key under
 * `pullRequestApprovals` and the values it needs.
 */
export type PullRequestApprovalErrorMessage =
  | { key: `reasons.${PullRequestApprovalRefusal}` }
  | { key: "errors.commitWithoutLogin"; values: { commitSha: string } }
  | { key: "errors.commitsIncomplete"; values: { limit: string } }
  | { key: `errors.${Exclude<PullRequestApprovalErrorKey, "commitWithoutLogin" | "commitsIncomplete">}` };

/** Codes whose words do not depend on the request or its error values. */
const FIXED_KEYS: ReadonlyMap<string, PullRequestApprovalErrorKey> = new Map([
  [PULL_REQUEST_APPROVAL_ERROR_CODES.agentRefused, "agentRefused"],
  [PULL_REQUEST_APPROVAL_ERROR_CODES.roleRefused, "roleRefused"],
  [PULL_REQUEST_APPROVAL_ERROR_CODES.alreadyApproved, "alreadyApproved"],
  [PULL_REQUEST_APPROVAL_ERROR_CODES.githubNotConfigured, "notConnected"],
  [PULL_REQUEST_APPROVAL_ERROR_CODES.pullRequestNotFound, "pullRequestNotFound"],
  [PULL_REQUEST_APPROVAL_ERROR_CODES.approvalsAppNotConfigured, "approvalsAppNotConfigured"],
  [PULL_REQUEST_APPROVAL_ERROR_CODES.githubCredentialsRefused, "credentialsRefused"],
  [PULL_REQUEST_APPROVAL_ERROR_CODES.githubRateLimited, "rateLimited"],
]);

/**
 * The words for a failed read of the approval view (`"view"`) or a failed
 * approval (`"approve"`) of `repository`; null for any other failure, which
 * the caller shows with the server's own message.
 *
 * A refusal names its reason as the view does, so the approver reads the same
 * words before and after pressing Approve. GitHub unreachable during an
 * approval may still have created the check, so it asks to approve again,
 * which completes such an approval.
 */
export function pullRequestApprovalErrorMessage(
  error: unknown,
  context: "view" | "approve",
  repository: string,
): PullRequestApprovalErrorMessage | null {
  if (!isApiError(error) || !error.code) return null;
  const values = error.errorValues;

  switch (error.code) {
    case PULL_REQUEST_APPROVAL_ERROR_CODES.refused: {
      const reason = PullRequestApprovalRefusalSchema.safeParse(values[PULL_REQUEST_APPROVAL_ERROR_VALUES.reason]);
      return reason.success ? { key: `reasons.${reason.data}` } : { key: "errors.refused" };
    }
    case PULL_REQUEST_APPROVAL_ERROR_CODES.conflict:
      // Only a moved head names the current one; without it the same head is
      // being approved by another request that has not finished yet.
      return typeof values[PULL_REQUEST_APPROVAL_ERROR_VALUES.currentHeadSha] === "string"
        ? { key: "errors.headMoved" }
        : { key: "errors.approvalInProgress" };
    case PULL_REQUEST_APPROVAL_ERROR_CODES.validation:
      return validationMessage(values, repository);
    case PULL_REQUEST_APPROVAL_ERROR_CODES.githubUnreachable:
      return { key: context === "approve" ? "errors.unconfirmed" : "errors.unreachable" };
    default: {
      const key = FIXED_KEYS.get(error.code);
      return key ? ({ key: `errors.${key}` } as PullRequestApprovalErrorMessage) : null;
    }
  }
}

/**
 * The 422 causes the approver can act on. A field error of a malformed
 * request names no cause of its own and gets the server's message.
 */
function validationMessage(
  values: Record<string, unknown>,
  repository: string,
): PullRequestApprovalErrorMessage | null {
  const commitSha = values[PULL_REQUEST_APPROVAL_ERROR_VALUES.commitSha];
  if (typeof commitSha === "string") {
    return { key: "errors.commitWithoutLogin", values: { commitSha: commitSha.slice(0, SHORT_SHA_LENGTH) } };
  }
  const commitLimit = values[PULL_REQUEST_APPROVAL_ERROR_VALUES.commitLimit];
  if (typeof commitLimit === "number" || typeof commitLimit === "string") {
    return { key: "errors.commitsIncomplete", values: { limit: String(commitLimit) } };
  }
  // The repository refusal echoes the name that was sent; a field error of
  // the same name carries a message instead.
  const refusedRepository = values[PULL_REQUEST_APPROVAL_ERROR_VALUES.repository];
  if (typeof refusedRepository === "string" && refusedRepository.toLowerCase() === repository.toLowerCase()) {
    return { key: "errors.repositoryNotListed" };
  }
  return null;
}
