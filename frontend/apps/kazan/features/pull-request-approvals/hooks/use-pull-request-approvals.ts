"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { useTranslations } from "next-intl";
import { toast } from "sonner";
import { useChatOrganizationId } from "@/features/chat/hooks/use-chat-messages";
import { requirePullRequestData } from "@/features/pull-requests/api";
import { approvePullRequest, getPullRequestApprovalView } from "../api";
import {
  PullRequestApprovalRefusal,
  type PullRequestApprovalRequest,
  type PullRequestApprovalResponse,
  type PullRequestApprovalViewResponse,
} from "../schemas";
import { PULL_REQUEST_APPROVAL_KEYS } from "./query-keys";

/**
 * Keys live in the boundary-safe `./query-keys` module so the approval page
 * can prefetch under them on the server. Re-exported for client consumers.
 */
export { PULL_REQUEST_APPROVAL_KEYS };

/**
 * The view with a confirmed approval of its own head: the head counts as
 * approved, so Approve gives way to the approval until the refetch returns.
 * An approval of another head, or one GitHub has not confirmed, changes
 * nothing; the refetch decides.
 */
export function withApproval(
  view: PullRequestApprovalViewResponse,
  approval: PullRequestApprovalResponse,
): PullRequestApprovalViewResponse {
  if (approval.headSha !== view.headSha || approval.checkRunId === null) return view;
  return { ...view, approval, canApprove: false, reason: PullRequestApprovalRefusal.ALREADY_APPROVED };
}

/**
 * The approval view of one pull request, read from GitHub at its current
 * head. Disabled until the organization and the pull request are known.
 */
export function usePullRequestApprovalView(repository: string | undefined, number: number | undefined) {
  const orgId = useChatOrganizationId();
  return useQuery({
    queryKey: PULL_REQUEST_APPROVAL_KEYS.view(orgId ?? "", repository ?? "", number ?? 0),
    queryFn: async () =>
      requirePullRequestData(
        await getPullRequestApprovalView({ repository: repository as string, number: number as number }),
      ),
    enabled: !!orgId && !!repository && number !== undefined,
  });
}

/**
 * Approves a pull request at the head the approver saw. Success stores the
 * approval in the view at once and reads the view again.
 *
 * A failure is not toasted: the approval panel shows every refusal next to
 * the Approve button, where the approver acts on it. The view is read again
 * on a failure too, because a refusal usually means the pull request changed:
 * a new head, an approval by someone else, a new push by the reader.
 */
export function useApprovePullRequest() {
  const queryClient = useQueryClient();
  const orgId = useChatOrganizationId();
  const t = useTranslations("pullRequestApprovals");

  const refreshView = async (request: PullRequestApprovalRequest) => {
    if (!orgId) return;
    await queryClient.invalidateQueries({
      queryKey: PULL_REQUEST_APPROVAL_KEYS.view(orgId, request.repository, request.number),
    });
  };

  return useMutation({
    mutationFn: (request: PullRequestApprovalRequest) => approvePullRequest(request),
    onSuccess: async (response, request) => {
      toast.success(t("messages.approved"));
      const approval = response.data;
      if (orgId && approval) {
        queryClient.setQueryData<PullRequestApprovalViewResponse>(
          PULL_REQUEST_APPROVAL_KEYS.view(orgId, request.repository, request.number),
          (view) => (view ? withApproval(view, approval) : view),
        );
      }
      await refreshView(request);
    },
    onError: async (_error, request) => {
      await refreshView(request);
    },
  });
}
