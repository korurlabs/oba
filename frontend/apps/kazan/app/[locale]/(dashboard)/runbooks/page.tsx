import type { Metadata } from "next";
import { getTranslations } from "next-intl/server";
import { dehydrate, HydrationBoundary } from "@tanstack/react-query";
import { makeQueryClient } from "@oba/shared/providers/query-client";
import { auth } from "@oba/shared/libs/auth";
import { prefetchMe } from "@oba/shared/features/users/api/prefetch-me";
import { isKazanClosedOnServer } from "@/components/layout/kazan-access-server";
import { listRunbooks } from "@/features/runbooks/api";
import { RUNBOOK_KEYS } from "@/features/runbooks/hooks/query-keys";
import {
  loadRunbookFilterParams,
  toRunbookListParams,
} from "@/features/runbooks/hooks/runbook-filter-params";
import { RunbookAccessGate } from "@/features/runbooks/components/runbook-access-gate";
import { RunbookList } from "@/features/runbooks/components/runbook-list";
import { isRunbooksClosedOnServer } from "@/features/runbooks/lib/runbook-access-server";

export async function generateMetadata(): Promise<Metadata> {
  const t = await getTranslations("runbooks");
  return { title: t("title"), description: t("description") };
}

interface RunbooksPageProps {
  searchParams: Promise<Record<string, string | string[] | undefined>>;
}

/**
 * Runbooks: the step-by-step procedures that drills prove. Server-prefetches
 * the "me" query, which decides whether the write controls show, and the list
 * the URL names, parsed with the client's own parsers, so the table renders
 * with data in the first HTML payload. The dashboard layout already gates
 * auth; a guest of the organization, whom the API refuses the runbooks, gets
 * the gate's no-access state instead.
 */
export default async function RunbooksPage({ searchParams }: RunbooksPageProps) {
  const queryClient = makeQueryClient();

  // Best-effort: on a failed prefetch the client fetches through useGetMe.
  const session = await auth();
  await prefetchMe(queryClient, session?.accessToken, "runbooks-page");

  // Best-effort as well: on a failure the client fetches through
  // useRunbooks. Skipped without Kazan in the organization and for a guest:
  // the API would refuse it, and a no-access state takes the page.
  if (!(await isKazanClosedOnServer()) && !(await isRunbooksClosedOnServer())) {
    const params = toRunbookListParams(loadRunbookFilterParams(await searchParams));
    try {
      queryClient.setQueryData(RUNBOOK_KEYS.list(params), await listRunbooks(params));
    } catch (error) {
      const message = error instanceof Error ? `${error.name}: ${error.message}` : String(error);
      console.error("[runbooks-page] prefetch failed, client will refetch:", message);
    }
  }

  return (
    <HydrationBoundary state={dehydrate(queryClient)}>
      <RunbookAccessGate>
        <RunbookList />
      </RunbookAccessGate>
    </HydrationBoundary>
  );
}
