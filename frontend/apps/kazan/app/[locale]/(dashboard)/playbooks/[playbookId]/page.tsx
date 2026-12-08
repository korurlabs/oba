import type { Metadata } from "next";
import { getTranslations } from "next-intl/server";
import { dehydrate, HydrationBoundary } from "@tanstack/react-query";
import { makeQueryClient } from "@oba/shared/providers/query-client";
import { auth } from "@oba/shared/libs/auth";
import { prefetchMe } from "@oba/shared/features/users/api/prefetch-me";
import { isKazanClosedOnServer } from "@/components/layout/kazan-access-server";
import { getPlaybook } from "@/features/playbooks/api";
import { PLAYBOOK_KEYS } from "@/features/playbooks/hooks/query-keys";
import { PlaybookAccessGate } from "@/features/playbooks/components/playbook-access-gate";
import { PlaybookDetail } from "@/features/playbooks/components/playbook-detail";
import { isPlaybooksClosedOnServer } from "@/features/playbooks/lib/playbook-access-server";

export async function generateMetadata(): Promise<Metadata> {
  const t = await getTranslations("playbooks");
  return { title: t("title") };
}

interface PlaybookPageProps {
  params: Promise<{ playbookId: string }>;
}

/**
 * One playbook with its steps. Server-prefetches the "me" query, which
 * decides whether the edit and delete controls show, and the playbook, so the
 * steps render in the first HTML payload. Both are best-effort: on a failure,
 * including a playbook that is gone, the client fetches again and shows the
 * server's answer. A guest gets the gate's no-access state instead.
 */
export default async function PlaybookPage({ params }: PlaybookPageProps) {
  const { playbookId } = await params;
  const queryClient = makeQueryClient();

  const session = await auth();
  await prefetchMe(queryClient, session?.accessToken, "playbook-page");

  // Skipped without Kazan in the organization and for a guest: the API would
  // refuse it, and a no-access state takes the page.
  if (!(await isKazanClosedOnServer()) && !(await isPlaybooksClosedOnServer())) {
    try {
      queryClient.setQueryData(PLAYBOOK_KEYS.detail(playbookId), await getPlaybook(playbookId));
    } catch (error) {
      const message = error instanceof Error ? `${error.name}: ${error.message}` : String(error);
      console.error("[playbook-page] prefetch failed, client will refetch:", message);
    }
  }

  return (
    <HydrationBoundary state={dehydrate(queryClient)}>
      <PlaybookAccessGate>
        <PlaybookDetail playbookId={playbookId} />
      </PlaybookAccessGate>
    </HydrationBoundary>
  );
}
