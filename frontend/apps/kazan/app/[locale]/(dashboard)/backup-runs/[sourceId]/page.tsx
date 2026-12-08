import type { Metadata } from "next";
import { getTranslations } from "next-intl/server";
import { dehydrate, HydrationBoundary } from "@tanstack/react-query";
import { makeQueryClient } from "@oba/shared/providers/query-client";
import { auth } from "@oba/shared/libs/auth";
import { prefetchMe } from "@oba/shared/features/users/api/prefetch-me";
import { isKazanClosedOnServer } from "@/components/layout/kazan-access-server";
import { getBackupSource, listBackupRuns } from "@/features/backups/api";
import { BACKUP_KEYS } from "@/features/backups/hooks/query-keys";
import {
  loadBackupRunFilterParams,
  toBackupRunListParams,
} from "@/features/backups/hooks/backup-filter-params";
import { isBackupsClosedOnServer } from "@/features/backups/lib/backup-access-server";
import { isBackupSourceNotFound } from "@/features/backups/lib/backup-errors";
import { BackupAccessGate } from "@/features/backups/components/backup-access-gate";
import { BackupSourceDetail } from "@/features/backups/components/backup-source-detail";

export async function generateMetadata(): Promise<Metadata> {
  const t = await getTranslations("backupRuns");
  return { title: t("title"), description: t("description") };
}

interface BackupSourcePageProps {
  params: Promise<{ sourceId: string }>;
  searchParams: Promise<Record<string, string | string[] | undefined>>;
}

/**
 * One backup source with its protection, containers and runs. Server-
 * prefetches the "me" query, which decides whether the check and remove
 * controls show, the source, and the page of its runs that the URL names,
 * parsed with the client's own parsers, so the page renders with data in the
 * first HTML payload. The dashboard layout already gates auth; a guest of the
 * organization, whom the API refuses the backups, gets the gate's no-access
 * state instead.
 */
export default async function BackupSourcePage({ params, searchParams }: BackupSourcePageProps) {
  const { sourceId } = await params;
  const queryClient = makeQueryClient();

  // Best-effort: on a failed prefetch the client fetches through useGetMe.
  const session = await auth();
  await prefetchMe(queryClient, session?.accessToken, "backup-source-page");

  // Best-effort as well: on a failure the client fetches through its hooks
  // and shows the server's answer, the not-found state included. Skipped
  // without Kazan in the organization and for a guest: the API would refuse
  // it, and a no-access state takes the page.
  if (!(await isKazanClosedOnServer()) && !(await isBackupsClosedOnServer())) {
    const query = await searchParams;
    // The same request the page's run table builds: this source only, no started-by filter.
    const runParams = toBackupRunListParams({
      ...loadBackupRunFilterParams(query),
      sourceId,
      startedBy: null,
    });
    const [source, runs] = await Promise.allSettled([
      getBackupSource(sourceId),
      listBackupRuns(runParams),
    ]);
    if (source.status === "fulfilled") {
      queryClient.setQueryData(BACKUP_KEYS.source(sourceId), source.value);
    } else if (!isBackupSourceNotFound(source.reason)) {
      logPrefetchFailure("source", source.reason);
    }
    if (runs.status === "fulfilled") {
      queryClient.setQueryData(BACKUP_KEYS.runs(runParams), runs.value);
    } else {
      logPrefetchFailure("runs", runs.reason);
    }
  }

  return (
    <HydrationBoundary state={dehydrate(queryClient)}>
      <BackupAccessGate>
        <BackupSourceDetail sourceId={sourceId} />
      </BackupAccessGate>
    </HydrationBoundary>
  );
}

function logPrefetchFailure(query: string, error: unknown) {
  const message = error instanceof Error ? `${error.name}: ${error.message}` : String(error);
  console.error(`[backup-source-page] ${query} prefetch failed, client will refetch:`, message);
}
