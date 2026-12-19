"use client";

import { useCallback, useEffect, useMemo, useState, type ReactNode } from "react";
import { useTranslations } from "next-intl";
import { ArrowLeft, History, Loader2, RefreshCw, Trash2 } from "lucide-react";
import type { SenseyTablePaginationConfig } from "@oba/shared/components/sensey-table";
import { useDateFormat } from "@oba/shared/i18n/use-date-format";
import { useGetMe } from "@oba/shared/features/users/hooks/use-get-me";
import { Link, useRouter } from "@oba/shared/libs/i18n/navigation";
import { Button } from "@/components/ui/button";
import { EmptyState } from "@oba/ui/sky/page-states";
import { inlineAlertVariants } from "@/components/ui/inline-alert";
import { Skeleton } from "@/components/ui/skeleton";
import { ComplianceLoadError } from "@/features/compliance/components/compliance-load-error";
import { isOrganizationAdmin } from "@/features/updates/lib/organization-admin";
import { useBackupRunFilterParams, toBackupRunListParams } from "../hooks/use-backup-filter-params";
import { useBackupRuns, useBackupSource, useSyncBackupSource } from "../hooks/use-backups";
import { backupErrorKeyOfCode, isBackupSourceNotFound } from "../lib/backup-errors";
import {
  backupStatusReasonKey,
  backupSystemTypeKey,
  isStorageBlobSource,
} from "../lib/backup-status";
import {
  BACKUP_RUN_PAGE_SIZE_OPTIONS,
  BackupSourceStatus,
  type BackupRunListResponse,
  type BackupSortDirection,
  type BackupSourceDetailResponse,
} from "../schemas";
import { BackupContainerTable } from "./backup-container-table";
import { BackupProtectionCard } from "./backup-protection-card";
import { BackupRunTable } from "./backup-run-table";
import { BackupSourceDeleteDialog } from "./backup-source-delete-dialog";
import { BackupStatusChip } from "./backup-status-chip";

const BACKUPS_PATH = "/backup-runs";

/** The ISO 8601 period the schedule sentence selects on when the vault's period is not known. */
const UNKNOWN_PERIOD = "other";

/**
 * One backup source on its own page: its health and why, where it lives,
 * how it is protected, which containers the vault copies (file storage
 * only) and every run Azure reported for it. Every member reads it; only an
 * OWNER or ADMIN of the default organization asks Azure again or removes
 * the source, which the server enforces as well. An id that is unknown or
 * belongs to another organization shows a not-found state, since the server
 * answers both the same way.
 */
export function BackupSourceDetail({ sourceId }: { sourceId: string }) {
  const t = useTranslations("backupRuns");
  const tErrors = useTranslations("errors");
  const router = useRouter();
  const { data: meResponse } = useGetMe();
  const me = meResponse?.data;
  const canManage = isOrganizationAdmin(me, me?.defaultOrganizationId);

  // Once removed, the source is no longer read, so the page does not flash
  // its not-found state while it moves back to the list.
  const [isRemoved, setIsRemoved] = useState(false);
  const sourceQuery = useBackupSource(isRemoved ? null : sourceId);
  const source = sourceQuery.data?.data;

  const { mutate: syncSource, isPending: isSyncing } = useSyncBackupSource();
  const handleSync = useCallback(() => syncSource(sourceId), [syncSource, sourceId]);

  const [isRemoveOpen, setIsRemoveOpen] = useState(false);
  const handleRemoved = useCallback(() => {
    setIsRemoved(true);
    router.push(BACKUPS_PATH);
  }, [router]);

  const goToBackups = useCallback(() => router.push(BACKUPS_PATH), [router]);

  if (isRemoved) return null;

  if (sourceQuery.isError) {
    if (isBackupSourceNotFound(sourceQuery.error)) {
      return (
        <DetailFrame breadcrumb={<Breadcrumb name={null} />}>
          <EmptyState
            title={t("detail.notFoundTitle")}
            description={t("detail.notFoundDescription")}
            action={
              <Button type="button" variant="outline" onClick={goToBackups}>
                <ArrowLeft aria-hidden />
                {t("detail.back")}
              </Button>
            }
          />
        </DetailFrame>
      );
    }
    return (
      <DetailFrame breadcrumb={<Breadcrumb name={null} />}>
        <ComplianceLoadError
          message={tErrors("somethingWentWrong")}
          isRetrying={sourceQuery.isFetching}
          onRetry={() => void sourceQuery.refetch()}
        />
      </DetailFrame>
    );
  }

  if (!source) {
    return (
      <DetailFrame breadcrumb={<Breadcrumb name={null} />}>
        <div className="flex flex-col gap-6" aria-busy="true">
          <Skeleton className="h-16 w-full" />
          <div className="grid gap-6 lg:grid-cols-2">
            <Skeleton className="h-72 w-full" />
            <Skeleton className="h-72 w-full" />
          </div>
          <Skeleton className="h-64 w-full" />
        </div>
      </DetailFrame>
    );
  }

  const isStorageBlob = isStorageBlobSource(source);

  return (
    <DetailFrame breadcrumb={<Breadcrumb name={source.name} />}>
      <SourceHeader
        source={source}
        actions={
          canManage && (
            <div className="flex shrink-0 flex-wrap gap-2">
              <Button variant="outline" size="sm" disabled={isSyncing} onClick={handleSync}>
                {isSyncing ? (
                  <Loader2 className="h-4 w-4 animate-spin" />
                ) : (
                  <RefreshCw className="h-4 w-4" />
                )}
                {t("sources.sync")}
              </Button>
              <Button
                variant="outline"
                size="sm"
                className="text-destructive hover:text-destructive border-destructive/40"
                onClick={() => setIsRemoveOpen(true)}
              >
                <Trash2 className="h-4 w-4" />
                {t("detail.remove")}
              </Button>
            </div>
          )
        }
      />

      <div className={isStorageBlob ? "grid items-start gap-6 lg:grid-cols-2" : "grid gap-6"}>
        <BackupProtectionCard source={source} />
        {isStorageBlob && <BackupContainerTable containers={source.containers} />}
      </div>

      <BackupSourceRuns source={source} />

      {canManage && (
        <BackupSourceDeleteDialog
          source={source}
          open={isRemoveOpen}
          onOpenChange={setIsRemoveOpen}
          onDeleted={handleRemoved}
        />
      )}
    </DetailFrame>
  );
}

function DetailFrame({ breadcrumb, children }: { breadcrumb: ReactNode; children: ReactNode }) {
  return (
    <div className="mx-auto flex w-full max-w-6xl flex-col gap-6 px-4 py-6 sm:px-6 sm:py-8">
      {breadcrumb}
      {children}
    </div>
  );
}

/** "Backups / {name}"; the name is left out while the source loads or failed to load. */
function Breadcrumb({ name }: { name: string | null }) {
  const t = useTranslations("backupRuns");
  return (
    <nav aria-label={t("detail.breadcrumb")} className="text-muted-foreground text-sm">
      <ol className="flex flex-wrap items-center gap-1.5">
        <li>
          <Link href={BACKUPS_PATH} className="text-primary hover:underline">
            {t("detail.breadcrumb")}
          </Link>
        </li>
        {name && (
          <>
            <li aria-hidden>/</li>
            <li aria-current="page" className="text-foreground min-w-0 truncate">
              {name}
            </li>
          </>
        )}
      </ol>
    </nav>
  );
}

/**
 * The source's name, status and why, then one line with its type, where it
 * lives in Azure, its last successful backup and when Kazan last asked Azure.
 * A source Kazan could not check also names Azure's refusal.
 */
function SourceHeader({
  source,
  actions,
}: {
  source: BackupSourceDetailResponse;
  actions: ReactNode;
}) {
  const t = useTranslations("backupRuns");
  const dates = useDateFormat();

  const facts = [
    t(backupSystemTypeKey(source.system)),
    t("detail.location", {
      subscription: source.subscriptionName ?? source.subscriptionId,
      resourceGroup: source.resourceGroup,
    }),
    source.lastBackupAt
      ? t("detail.lastBackup", { time: dates.formatDateTime(source.lastBackupAt) })
      : t("detail.noBackupYet"),
    source.lastSyncedAt
      ? t("detail.checked", { time: dates.formatDateTime(source.lastSyncedAt) })
      : t("detail.notChecked"),
  ];

  const checkFailed = source.status === BackupSourceStatus.FAILING && source.lastError;
  const lastErrorKey = backupErrorKeyOfCode(source.lastError);

  return (
    <header className="border-primary/25 flex flex-wrap items-start justify-between gap-4 border-b border-dashed pb-4">
      <div className="flex min-w-0 flex-col gap-1.5">
        <div className="flex flex-wrap items-center gap-3">
          <h1 className="text-foreground flex min-w-0 items-center gap-2.5 text-2xl font-semibold">
            <span aria-hidden className="size-2 shrink-0 bg-(--kazan-grid-mark)" />
            <span className="min-w-0 break-all">{source.name}</span>
          </h1>
          <BackupStatusChip status={source.status} />
        </div>
        <p className="text-foreground text-sm">{t(backupStatusReasonKey(source.statusReason))}</p>
        {checkFailed && (
          <p className="text-destructive text-xs">
            {lastErrorKey && <span>{t(`errors.${lastErrorKey}`)} </span>}
            <span className="text-muted-foreground font-mono">{source.lastError}</span>
          </p>
        )}
        <p className="text-muted-foreground text-sm">{facts.join(" · ")}</p>
      </div>
      {actions}
    </header>
  );
}

/**
 * Every run of the source, newest first unless the reader sorts otherwise,
 * with a plain sentence above the table on what one run is. The page, size
 * and sort live in the URL, so a link or a reload shows the same view; the
 * run list's source and started-by filters do not apply on this page.
 */
function BackupSourceRuns({ source }: { source: BackupSourceDetailResponse }) {
  const t = useTranslations("backupRuns");
  const tErrors = useTranslations("errors");

  const [filters, setFilters] = useBackupRunFilterParams();
  const updateFilters = useCallback(
    (patch: Parameters<typeof setFilters>[0]) => {
      void setFilters(patch);
    },
    [setFilters]
  );
  const params = useMemo(
    () => toBackupRunListParams({ ...filters, sourceId: source.id, startedBy: null }),
    [filters, source.id]
  );
  const runsQuery = useBackupRuns(params);
  const runs = useMemo((): BackupRunListResponse[] => runsQuery.data?.data ?? [], [runsQuery.data]);
  const totalPages = runsQuery.data?.pagination?.totalPages ?? 0;
  const totalElements = runsQuery.data?.pagination?.totalElements ?? 0;

  // A link to a page past the last one moves to the last that exists.
  useEffect(() => {
    if (totalPages > 0 && filters.page > totalPages) updateFilters({ page: totalPages });
  }, [filters.page, totalPages, updateFilters]);

  const handleSortChange = useCallback(
    (sortBy: string | null, sortDirection: BackupSortDirection | null) =>
      updateFilters({ sortBy, sortDirection, page: 1 }),
    [updateFilters]
  );

  const pagination: SenseyTablePaginationConfig = {
    page: filters.page,
    pageSize: filters.amount,
    totalElements,
    totalPages,
    pageSizeOptions: BACKUP_RUN_PAGE_SIZE_OPTIONS,
    onPageChange: (page) => updateFilters({ page }),
    onPageSizeChange: (amount) => updateFilters({ amount, page: 1 }),
  };

  const runsEmpty = (
    <div className="flex flex-col items-center gap-2 px-4 py-10 text-center">
      <span
        aria-hidden
        className="border-primary/40 text-primary mb-2 flex size-12 items-center justify-center border border-dashed"
      >
        <History className="size-6" />
      </span>
      <span className="text-foreground text-sm font-semibold">{t("runs.emptyTitle")}</span>
      <span className="text-muted-foreground text-sm">{t("runs.emptySource")}</span>
    </div>
  );

  return (
    <section className="flex flex-col gap-3" aria-labelledby="backup-source-runs-heading">
      <h2 id="backup-source-runs-heading" className="kazan-grid-label flex items-center gap-2">
        {t("runs.title")}
      </h2>
      <RunsExplainer source={source} />
      {runsQuery.isError ? (
        <ComplianceLoadError
          message={tErrors("somethingWentWrong")}
          isRetrying={runsQuery.isFetching}
          onRetry={() => void runsQuery.refetch()}
        />
      ) : (
        <BackupRunTable
          variant="source"
          runs={runs}
          isLoading={runsQuery.isPending}
          pagination={pagination}
          sortBy={filters.sortBy}
          sortDirection={filters.sortDirection}
          onSortChange={handleSortChange}
          emptyMessage={runsEmpty}
        />
      )}
    </section>
  );
}

/**
 * What one run of this source is: for file storage, a copy of its
 * containers into the vault on the vault's schedule; for PostgreSQL, a
 * backup Azure took of the server. Both say where a restore is done and what
 * "Started by" means. A schedule Kazan has not read yet is left out rather
 * than shown half filled.
 */
function RunsExplainer({ source }: { source: BackupSourceDetailResponse }) {
  const t = useTranslations("backupRuns");
  const bold = (chunks: ReactNode) => <b>{chunks}</b>;

  let sentences: ReactNode;
  if (isStorageBlobSource(source)) {
    const hasSchedule = source.scheduleTime !== null && source.retentionDays !== null;
    sentences = (
      <>
        {t.rich("explainer.storageBlob", {
          count: source.containerCount ?? source.containers.length,
          source: source.resourceName,
          vault: source.vaultName ?? t("notKnown"),
          b: bold,
        })}{" "}
        {hasSchedule && (
          <>
            {t("explainer.schedule", {
              period: source.schedulePeriod ?? UNKNOWN_PERIOD,
              time: source.scheduleTime ?? "",
              days: source.retentionDays ?? 0,
            })}{" "}
          </>
        )}
        {t("explainer.restoreVault")}
      </>
    );
  } else {
    sentences = t.rich("explainer.postgres", { source: source.resourceName, b: bold });
  }

  return (
    <div
      className={inlineAlertVariants({
        variant: "info",
        className: "text-foreground block text-sm leading-relaxed",
      })}
    >
      {sentences} {t("explainer.startedBy")}
    </div>
  );
}
