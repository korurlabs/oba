import { api } from "@/lib/api/client";
import type { ApiResponse } from "@oba/shared/schema";
import type {
  PullRequestApprovalQueryParams,
  PullRequestApprovalRequest,
  PullRequestApprovalResponse,
  PullRequestApprovalViewResponse,
} from "../schemas";

/** The approval view (GET) and the approval (POST) of a pull request share one path. */
export const PULL_REQUEST_APPROVALS_ROUTE = "/kazan/pull-request-approvals";

// Both calls go to the organization that owns the GitHub integration; any
// other answers 404 KAZ_NOT_016. Both refuse an agent (403 AGT_SEC_002) and a
// repository outside the approval list (422), and read GitHub, so they can
// answer 502 GHB_UPS_001/002 and 503 GHB_UPS_003.

/** The pull request at its current head, the people who worked on it, and whether the reader may approve. */
export async function getPullRequestApprovalView(params: PullRequestApprovalQueryParams) {
  const res = await api.get<ApiResponse<PullRequestApprovalViewResponse>>(PULL_REQUEST_APPROVALS_ROUTE, {
    params,
  });
  return res.data;
}

/**
 * Approves the pull request at `headSha` and posts the "Kazan human approval"
 * check on that commit; 201 with the approval. 403 KAZ_SEC_012 names the
 * refusal, 409 a moved or approved head, 422 a commit without a GitHub login.
 */
export async function approvePullRequest(data: PullRequestApprovalRequest) {
  const res = await api.post<ApiResponse<PullRequestApprovalResponse>>(PULL_REQUEST_APPROVALS_ROUTE, data);
  return res.data;
}
