import type { Metadata } from "next";
import { getTranslations } from "next-intl/server";
import { dehydrate, HydrationBoundary } from "@tanstack/react-query";
import { makeQueryClient } from "@oba/shared/providers/query-client";
import { auth } from "@oba/shared/libs/auth";
import { prefetchMe } from "@oba/shared/features/users/api/prefetch-me";
import { isKazanClosedOnServer } from "@/components/layout/kazan-access-server";
import { getRunbook } from "@/features/runbooks/api";
import { RUNBOOK_KEYS } from "@/features/runbooks/hooks/query-keys";
import { RunbookAccessGate } from "@/features/runbooks/components/runbook-access-gate";
import { RunbookDetail } from "@/features/runbooks/components/runbook-detail";
import { isRunbooksClosedOnServer } from "@/features/runbooks/lib/runbook-access-server";

export async function generateMetadata(): Promise<Metadata> {
  const t = await getTranslations("runbooks");
  return { title: t("title") };
}

interface RunbookPageProps {
  params: Promise<{ runbookId: string }>;
}

/**
 * One runbook with its steps. Server-prefetches the "me" query, which
 * decides whether the edit and delete controls show, and the runbook, so the
 * steps render in the first HTML payload. Both are best-effort: on a failure,
 * including a runbook that is gone, the client fetches again and shows the
 * server's answer. A guest gets the gate's no-access state instead.
 */
export default async function RunbookPage({ params }: RunbookPageProps) {
  const { runbookId } = await params;
  const queryClient = makeQueryClient();

  const session = await auth();
  await prefetchMe(queryClient, session?.accessToken, "runbook-page");

  // Skipped without Kazan in the organization and for a guest: the API would
  // refuse it, and a no-access state takes the page.
  if (!(await isKazanClosedOnServer()) && !(await isRunbooksClosedOnServer())) {
    try {
      queryClient.setQueryData(RUNBOOK_KEYS.detail(runbookId), await getRunbook(runbookId));
    } catch (error) {
      const message = error instanceof Error ? `${error.name}: ${error.message}` : String(error);
      console.error("[runbook-page] prefetch failed, client will refetch:", message);
    }
  }

  return (
    <HydrationBoundary state={dehydrate(queryClient)}>
      <RunbookAccessGate>
        <RunbookDetail runbookId={runbookId} />
      </RunbookAccessGate>
    </HydrationBoundary>
  );
}
