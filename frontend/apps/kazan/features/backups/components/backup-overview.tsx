"use client";

import { useCallback, useEffect, useMemo, useState } from "react";
import { useTranslations } from "next-intl";
import { History, Plus } from "lucide-react";
import type { SenseyTablePaginationConfig } from "@oba/shared/components/sensey-table";
import { useGetMe } from "@oba/shared/features/users/hooks/use-get-me";
import { Button } from "@/components/ui/button";
import { EmptyState } from "@oba/ui/sky/page-states";
import { PageHeading } from "@oba/ui/sky/page-heading";
import {
  Select,
  SelectContent,
  SelectItem,
  SelectTrigger,
  SelectValue,
} from "@/components/ui/select";
import { ComplianceLoadError } from "@/features/compliance/components/compliance-load-error";
import { isOrganizationAdmin } from "@/features/updates/lib/organization-admin";
import { useBackupRuns, useBackupSources, useSyncBackupSource } from "../hooks/use-backups";
import {
  toBackupRunListParams,
  toBackupSourceListParams,
  useBackupRunFilterParams,
  useBackupSourceFilterParams,
} from "../hooks/use-backup-filter-params";
import {
  BACKUP_RUN_PAGE_SIZE_OPTIONS,
  BACKUP_RUN_STARTED_BY,
  BackupRunStartedBySchema,
  type BackupRunListResponse,
  type BackupSortDirection,
  type BackupSourceListResponse,
} from "../schemas";
import { BackupRunTable } from "./backup-run-table";
import { BackupSourceDialog } from "./backup-source-dialog";
import { BackupSourceTable } from "./backup-source-table";

/** The value of the "all" option in the run filters; never an id or a started-by value. */
const ALL = "__all__";

/**
 * Backups: the organization's backup sources (PostgreSQL servers and file
 * storage accounts) with their health and why, and the recent runs of all of
 * them, newest first unless the reader sorts otherwise. Both lists are
 * sorted by the server; the filters, sort and page live in the URL, so a link
 * or a reload shows the same view. Every member reads it; only an OWNER or
 * ADMIN of the default organization adds sources and asks Azure again, which
 * the server enforces as well. A source's name opens its own page, where it
 * is also removed.
 */
export function BackupOverview() {
  const t = useTranslations("backupRuns");
  const tErrors = useTranslations("errors");
  const { data: meResponse } = useGetMe();
  const me = meResponse?.data;
  const canManage = isOrganizationAdmin(me, me?.defaultOrganizationId);

  const [sourceFilters, setSourceFilters] = useBackupSourceFilterParams();
  const handleSourceSortChange = useCallback(
    (sortBy: string | null, sortDirection: BackupSortDirection | null) => {
      void setSourceFilters({ sourcesSortBy: sortBy, sourcesSortDirection: sortDirection });
    },
    [setSourceFilters]
  );
  const sourcesQuery = useBackupSources(toBackupSourceListParams(sourceFilters));
  const sources = useMemo(
    (): BackupSourceListResponse[] => sourcesQuery.data?.data ?? [],
    [sourcesQuery.data]
  );
  const sourcesById = useMemo(
    () => new Map(sources.map((source) => [source.id, source])),
    [sources]
  );

  const [filters, setFilters] = useBackupRunFilterParams();
  const updateFilters = useCallback(
    (patch: Parameters<typeof setFilters>[0]) => {
      void setFilters(patch);
    },
    [setFilters]
  );
  // Query keys hash by value, so a new object with the same values reads the same page.
  const runsQuery = useBackupRuns(toBackupRunListParams(filters));
  const runs = useMemo((): BackupRunListResponse[] => runsQuery.data?.data ?? [], [runsQuery.data]);
  const totalPages = runsQuery.data?.pagination?.totalPages ?? 0;
  const totalElements = runsQuery.data?.pagination?.totalElements ?? 0;

  // A narrower filter can leave the page past the last one; move to the last that exists.
  useEffect(() => {
    if (totalPages > 0 && filters.page > totalPages) updateFilters({ page: totalPages });
  }, [filters.page, totalPages, updateFilters]);

  const handleRunSortChange = useCallback(
    (sortBy: string | null, sortDirection: BackupSortDirection | null) =>
      updateFilters({ sortBy, sortDirection, page: 1 }),
    [updateFilters]
  );

  const { mutateAsync: syncSource } = useSyncBackupSource();
  const [syncingIds, setSyncingIds] = useState<ReadonlySet<string>>(() => new Set());
  const handleSync = useCallback(
    (source: BackupSourceListResponse) => {
      // A mutation reports only its latest call, so each row's sync is
      // tracked by its own id and released when that sync settles.
      setSyncingIds((current) => new Set(current).add(source.id));
      void syncSource(source.id)
        .then(
          () => undefined,
          () => {
            // rule-10-no-op -- reason: the mutation's onError already toasts
            // the refusal; this handler only keeps the rejection from going
            // unhandled, so the row is released either way.
          }
        )
        .finally(() =>
          setSyncingIds((current) => {
            const next = new Set(current);
            next.delete(source.id);
            return next;
          })
        );
    },
    [syncSource]
  );

  const [isAddOpen, setIsAddOpen] = useState(false);
  const handleAdd = useCallback(() => setIsAddOpen(true), []);

  const pagination: SenseyTablePaginationConfig = {
    page: filters.page,
    pageSize: filters.amount,
    totalElements,
    totalPages,
    pageSizeOptions: BACKUP_RUN_PAGE_SIZE_OPTIONS,
    onPageChange: (page) => updateFilters({ page }),
    onPageSizeChange: (amount) => updateFilters({ amount, page: 1 }),
  };

  const sourcesEmpty = (
    <EmptyState
      title={t("sources.emptyTitle")}
      description={canManage ? t("sources.emptyAdmin") : t("sources.emptyMember")}
      action={
        canManage && (
          <Button type="button" onClick={handleAdd}>
            <Plus aria-hidden />
            {t("add.open")}
          </Button>
        )
      }
    />
  );

  const isNarrowed = Boolean(filters.sourceId || filters.startedBy);
  const runsEmpty = (
    <div className="flex flex-col items-center gap-2 px-4 py-10 text-center">
      <span
        aria-hidden
        className="border-primary/40 text-primary mb-2 flex size-12 items-center justify-center border border-dashed"
      >
        <History className="size-6" />
      </span>
      <span className="text-foreground text-sm font-semibold">
        {isNarrowed ? t("runs.emptyFiltered") : t("runs.emptyTitle")}
      </span>
      {isNarrowed ? (
        <Button
          variant="outline"
          size="sm"
          className="mt-2"
          onClick={() => updateFilters({ sourceId: null, startedBy: null, page: 1 })}
        >
          {t("runs.clearFilters")}
        </Button>
      ) : (
        <span className="text-muted-foreground text-sm">{t("runs.emptyDescription")}</span>
      )}
    </div>
  );

  const loadError = (isRetrying: boolean, onRetry: () => void) => (
    <ComplianceLoadError
      message={tErrors("somethingWentWrong")}
      isRetrying={isRetrying}
      onRetry={onRetry}
    />
  );

  const renderSources = () => {
    if (sourcesQuery.isError) {
      return loadError(sourcesQuery.isFetching, () => void sourcesQuery.refetch());
    }
    if (!sourcesQuery.isPending && sources.length === 0) {
      return sourcesEmpty;
    }
    return (
      <BackupSourceTable
        sources={sources}
        isLoading={sourcesQuery.isPending}
        canManage={canManage}
        syncingIds={syncingIds}
        selectedSourceId={filters.sourceId}
        sortBy={sourceFilters.sourcesSortBy}
        sortDirection={sourceFilters.sourcesSortDirection}
        onSortChange={handleSourceSortChange}
        emptyMessage={sourcesEmpty}
        onSync={handleSync}
      />
    );
  };

  return (
    <div className="mx-auto flex w-full max-w-6xl flex-col gap-6 px-4 py-6 sm:px-6 sm:py-8">
      <PageHeading
        title={t("title")}
        description={t("description")}
        actions={
          canManage && (
            <Button size="sm" className="shrink-0" onClick={handleAdd}>
              <Plus className="h-4 w-4" />
              {t("add.open")}
            </Button>
          )
        }
      />

      <section className="flex flex-col gap-3" aria-labelledby="backup-sources-heading">
        <h2 id="backup-sources-heading" className="kazan-grid-label flex items-center gap-2">
          {t("sources.title")}
        </h2>
        {renderSources()}
      </section>

      <section className="flex flex-col gap-3" aria-labelledby="backup-runs-heading">
        <div className="flex flex-wrap items-center gap-2">
          <h2 id="backup-runs-heading" className="kazan-grid-label flex items-center gap-2">
            {t("runs.title")}
          </h2>
          <div className="ml-auto flex flex-wrap items-center gap-2">
            <Select
              value={filters.sourceId ?? ALL}
              onValueChange={(value) =>
                updateFilters({ sourceId: value === ALL ? null : value, page: 1 })
              }
            >
              <SelectTrigger size="sm" className="w-48" aria-label={t("runs.filterSource")}>
                <SelectValue />
              </SelectTrigger>
              <SelectContent>
                <SelectItem value={ALL}>{t("runs.allSources")}</SelectItem>
                {sources.map((source) => (
                  <SelectItem key={source.id} value={source.id}>
                    {source.name}
                  </SelectItem>
                ))}
              </SelectContent>
            </Select>
            <Select
              value={filters.startedBy ?? ALL}
              onValueChange={(value) => {
                const startedBy = BackupRunStartedBySchema.safeParse(value);
                updateFilters({ startedBy: startedBy.success ? startedBy.data : null, page: 1 });
              }}
            >
              <SelectTrigger size="sm" className="w-44" aria-label={t("runs.filterStartedBy")}>
                <SelectValue />
              </SelectTrigger>
              <SelectContent>
                <SelectItem value={ALL}>{t("runs.allStartedBy")}</SelectItem>
                {BACKUP_RUN_STARTED_BY.map((startedBy) => (
                  <SelectItem key={startedBy} value={startedBy}>
                    {t(`startedBy.${startedBy}`)}
                  </SelectItem>
                ))}
              </SelectContent>
            </Select>
          </div>
        </div>
        {runsQuery.isError ? (
          loadError(runsQuery.isFetching, () => void runsQuery.refetch())
        ) : (
          <BackupRunTable
            runs={runs}
            sources={sourcesById}
            isLoading={runsQuery.isPending}
            pagination={pagination}
            sortBy={filters.sortBy}
            sortDirection={filters.sortDirection}
            onSortChange={handleRunSortChange}
            emptyMessage={runsEmpty}
          />
        )}
      </section>

      {canManage && <BackupSourceDialog open={isAddOpen} onOpenChange={setIsAddOpen} />}
    </div>
  );
}
