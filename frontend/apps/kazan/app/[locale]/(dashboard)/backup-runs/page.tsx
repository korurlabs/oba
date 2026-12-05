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
  DEFAULT_BACKUP_RUN_FILTERS,
  toBackupRunListParams,
} from "@/features/backups/lib/backup-run-params";
import {
  DEFAULT_BACKUP_SOURCE_SORT,
  toBackupSourceListParams,
} from "@/features/backups/lib/backup-source-params";
import { backupPrefetchOrganizationId } from "@/features/backups/lib/backup-access-server";
import { BackupAccessGate } from "@/features/backups/components/backup-access-gate";
import { BackupOverview } from "@/features/backups/components/backup-overview";

export async function generateMetadata(): Promise<Metadata> {
  const t = await getTranslations("backupRuns");
  return { title: t("title"), description: t("description") };
}

/**
 * Backup Runs: the organization's backup sources (Azure PostgreSQL flexible
 * servers) with their health, and the backups Azure took of them, newest
 * first. Server-prefetches the "me" query, which decides whether the add,
 * sync and delete controls show, the sources and the first page of runs in
 * their default order, so
 * the page renders with data in the first HTML payload. The dashboard layout
 * already gates auth; a guest of the organization, whom the API refuses the
 * backups, gets the gate's no-access state instead.
 */
export default async function BackupRunsPage() {
  const queryClient = makeQueryClient();

  // Best-effort: on a failed prefetch the client fetches through useGetMe.
  const session = await auth();
  await prefetchMe(queryClient, session?.accessToken, "backup-runs-page");

  // Best-effort as well: on a failure the client fetches through its hooks.
  // Skipped without Kazan in the organization and for a guest: the API would
  // refuse it, and a no-access state takes the page.
  const orgId = (await isKazanClosedOnServer()) ? null : await backupPrefetchOrganizationId();
  if (orgId) {
    const sourceParams = toBackupSourceListParams(DEFAULT_BACKUP_SOURCE_SORT);
    const runParams = toBackupRunListParams(DEFAULT_BACKUP_RUN_FILTERS);
    const [sources, runs] = await Promise.allSettled([
      listBackupSources(sourceParams),
      listBackupRuns(runParams),
    ]);
    if (sources.status === "fulfilled") {
      queryClient.setQueryData(BACKUP_KEYS.sources(orgId, sourceParams), sources.value);
    } else {
      logPrefetchFailure("sources", sources.reason);
    }
    if (runs.status === "fulfilled") {
      queryClient.setQueryData(BACKUP_KEYS.runs(orgId, runParams), runs.value);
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
