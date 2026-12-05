import type { Metadata } from "next";
import type { SearchParams } from "nuqs/server";
import { getTranslations } from "next-intl/server";
import { dehydrate, HydrationBoundary } from "@tanstack/react-query";
import { makeQueryClient } from "@oba/shared/providers/query-client";
import { auth } from "@oba/shared/libs/auth";
import { isKazanClosedOnServer } from "@/components/layout/kazan-access-server";
import { getPullRequestApprovalView } from "@/features/pull-request-approvals/api";
import { PullRequestApprovalScreen } from "@/features/pull-request-approvals/components/pull-request-approval-screen";
import { PULL_REQUEST_APPROVAL_KEYS } from "@/features/pull-request-approvals/hooks/query-keys";
import { pullRequestReferenceFromSearchParams } from "@/features/pull-request-approvals/lib/pull-request-reference";
import { requirePullRequestData } from "@/features/pull-requests/api";

interface PullRequestApprovalPageProps {
  searchParams: Promise<SearchParams>;
}

export async function generateMetadata(): Promise<Metadata> {
  const t = await getTranslations("pullRequestApprovals");
  return { title: t("title") };
}

/**
 * Pull request approval page: the pull request of `repository` and `number`
 * in the URL, with its approval panel, or a field for a pull request URL.
 *
 * Prefetches the approval view of the session's default organization, the
 * organization every request goes to. The prefetch is best-effort: on a
 * failure, including a refusal, the client fetches again and shows the
 * server's answer.
 */
export default async function PullRequestApprovalPage({ searchParams }: PullRequestApprovalPageProps) {
  const reference = pullRequestReferenceFromSearchParams(await searchParams);
  const queryClient = makeQueryClient();

  const session = await auth();
  const orgId = session?.user?.defaultOrganizationId || undefined;
  // Without a token the dashboard layout sends the user to sign in; a
  // request would only fail. Without Kazan in the organization the API would
  // refuse the view, and the no-access panel takes the place of the page.
  if (session?.accessToken && orgId && reference) {
    const kazanClosed = await isKazanClosedOnServer();
    if (!kazanClosed) {
      await getPullRequestApprovalView(reference)
        .then((response) =>
          queryClient.setQueryData(
            PULL_REQUEST_APPROVAL_KEYS.view(orgId, reference.repository, reference.number),
            requirePullRequestData(response),
          ),
        )
        .catch((error: unknown) => {
          const message = error instanceof Error ? `${error.name}: ${error.message}` : String(error);
          console.error("[pull-request-approval-page] approval view prefetch failed, client will refetch:", message);
        });
    }
  }

  return (
    <HydrationBoundary state={dehydrate(queryClient)}>
      <PullRequestApprovalScreen reference={reference} />
    </HydrationBoundary>
  );
}
