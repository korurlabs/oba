import type { Metadata } from "next";
import { getTranslations } from "next-intl/server";
import { dehydrate, HydrationBoundary } from "@tanstack/react-query";
import { makeQueryClient } from "@oba/shared/providers/query-client";
import { auth } from "@oba/shared/libs/auth";
import { prefetchMe } from "@oba/shared/features/users/api/prefetch-me";
import { isKazanClosedOnServer } from "@/components/layout/kazan-access-server";
import { listBackupRuns, listBackupSources } from "@/features/backups/api";
import { BACKUP_KEYS } from "@/features/backups/hooks/query-keys";
import {
  loadBackupRunFilterParams,
  loadBackupSourceFilterParams,
  toBackupRunListParams,
  toBackupSourceListParams,
} from "@/features/backups/hooks/backup-filter-params";
import { isBackupsClosedOnServer } from "@/features/backups/lib/backup-access-server";
import { BackupAccessGate } from "@/features/backups/components/backup-access-gate";
import { BackupOverview } from "@/features/backups/components/backup-overview";

export async function generateMetadata(): Promise<Metadata> {
  const t = await getTranslations("backupRuns");
  return { title: t("title"), description: t("description") };
}

interface BackupRunsPageProps {
  searchParams: Promise<Record<string, string | string[] | undefined>>;
}

/**
 * Backups: the organization's backup sources (Azure PostgreSQL flexible
 * servers and storage accounts backed up by an Azure Backup vault) with their
 * health, and the recent runs of all of them, newest first. Server-prefetches
 * the "me" query, which decides whether the add and check controls show, and
 * the sources and the page of runs that
 * the URL names, parsed with the client's own parsers, so the page renders
 * with data in the first HTML payload. The dashboard layout already gates
 * auth; a guest of the organization, whom the API refuses the backups, gets
 * the gate's no-access state instead.
 */
export default async function BackupRunsPage({ searchParams }: BackupRunsPageProps) {
  const queryClient = makeQueryClient();

  // Best-effort: on a failed prefetch the client fetches through useGetMe.
  const session = await auth();
  await prefetchMe(queryClient, session?.accessToken, "backup-runs-page");

  // Best-effort as well: on a failure the client fetches through its hooks.
  // Skipped without Kazan in the organization and for a guest: the API would
  // refuse it, and a no-access state takes the page.
  if (!(await isKazanClosedOnServer()) && !(await isBackupsClosedOnServer())) {
    const query = await searchParams;
    const sourceParams = toBackupSourceListParams(loadBackupSourceFilterParams(query));
    const runParams = toBackupRunListParams(loadBackupRunFilterParams(query));
    const [sources, runs] = await Promise.allSettled([
      listBackupSources(sourceParams),
      listBackupRuns(runParams),
    ]);
    if (sources.status === "fulfilled") {
      queryClient.setQueryData(BACKUP_KEYS.sources(sourceParams), sources.value);
    } else {
      logPrefetchFailure("sources", sources.reason);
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
        <BackupOverview />
      </BackupAccessGate>
    </HydrationBoundary>
  );
}

function logPrefetchFailure(query: string, error: unknown) {
  const message = error instanceof Error ? `${error.name}: ${error.message}` : String(error);
  console.error(`[backup-runs-page] ${query} prefetch failed, client will refetch:`, message);
}
