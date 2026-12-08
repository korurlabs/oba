import type { Metadata } from "next";
import { getTranslations } from "next-intl/server";
import { dehydrate, HydrationBoundary } from "@tanstack/react-query";
import { makeQueryClient } from "@oba/shared/providers/query-client";
import { auth } from "@oba/shared/libs/auth";
import { prefetchMe } from "@oba/shared/features/users/api/prefetch-me";
import { isKazanClosedOnServer } from "@/components/layout/kazan-access-server";
import { listPlaybooks } from "@/features/playbooks/api";
import { PLAYBOOK_KEYS } from "@/features/playbooks/hooks/query-keys";
import {
  loadPlaybookFilterParams,
  toPlaybookListParams,
} from "@/features/playbooks/hooks/playbook-filter-params";
import { PlaybookAccessGate } from "@/features/playbooks/components/playbook-access-gate";
import { PlaybookList } from "@/features/playbooks/components/playbook-list";
import { isPlaybooksClosedOnServer } from "@/features/playbooks/lib/playbook-access-server";

export async function generateMetadata(): Promise<Metadata> {
  const t = await getTranslations("playbooks");
  return { title: t("title"), description: t("description") };
}

interface PlaybooksPageProps {
  searchParams: Promise<Record<string, string | string[] | undefined>>;
}

/**
 * Playbooks: the step-by-step procedures that drills prove. Server-prefetches
 * the "me" query, which decides whether the write controls show, and the list
 * the URL names, parsed with the client's own parsers, so the table renders
 * with data in the first HTML payload. The dashboard layout already gates
 * auth; a guest of the organization, whom the API refuses the playbooks, gets
 * the gate's no-access state instead.
 */
export default async function PlaybooksPage({ searchParams }: PlaybooksPageProps) {
  const queryClient = makeQueryClient();

  // Best-effort: on a failed prefetch the client fetches through useGetMe.
  const session = await auth();
  await prefetchMe(queryClient, session?.accessToken, "playbooks-page");

  // Best-effort as well: on a failure the client fetches through
  // usePlaybooks. Skipped without Kazan in the organization and for a guest:
  // the API would refuse it, and a no-access state takes the page.
  if (!(await isKazanClosedOnServer()) && !(await isPlaybooksClosedOnServer())) {
    const params = toPlaybookListParams(loadPlaybookFilterParams(await searchParams));
    try {
      queryClient.setQueryData(PLAYBOOK_KEYS.list(params), await listPlaybooks(params));
    } catch (error) {
      const message = error instanceof Error ? `${error.name}: ${error.message}` : String(error);
      console.error("[playbooks-page] prefetch failed, client will refetch:", message);
    }
  }

  return (
    <HydrationBoundary state={dehydrate(queryClient)}>
      <PlaybookAccessGate>
        <PlaybookList />
      </PlaybookAccessGate>
    </HydrationBoundary>
  );
}
