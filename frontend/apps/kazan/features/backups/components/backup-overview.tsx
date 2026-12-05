"use client";

import { useCallback, useEffect, useMemo, useState } from "react";
import { useTranslations } from "next-intl";
import { DatabaseBackup, History, Plus } from "lucide-react";
import type { SenseyTablePaginationConfig } from "@oba/shared/components/sensey-table";
import { useGetMe } from "@oba/shared/features/users/hooks/use-get-me";
import { Button } from "@/components/ui/button";
import { EmptyState } from "@/components/ui/empty-state";
import { PageHeader } from "@/components/ui/page-header";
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
  DEFAULT_BACKUP_RUN_FILTERS,
  DEFAULT_BACKUP_RUN_SORT_BY,
  DEFAULT_BACKUP_RUN_SORT_DIRECTION,
  toBackupRunListParams,
  type BackupRunFilters,
} from "../lib/backup-run-params";
import {
  DEFAULT_BACKUP_SOURCE_SORT,
  toBackupSourceListParams,
  type BackupSourceSort,
} from "../lib/backup-source-params";
import {
  BACKUP_RUN_KINDS,
  BACKUP_RUN_PAGE_SIZE_OPTIONS,
  BackupRunKindSchema,
  type BackupRun,
  type BackupSortDirection,
  type BackupSource,
} from "../schemas";
import { BackupRunTable } from "./backup-run-table";
import { BackupSourceDeleteDialog } from "./backup-source-delete-dialog";
import { BackupSourceDialog } from "./backup-source-dialog";
import { BackupSourceTable } from "./backup-source-table";

/** The value of the "all" option in the run filters; never an id or a kind. */
const ALL = "__all__";

/**
 * Backup Runs: the organization's backup sources with their health, and the
 * backups Azure took of them, newest first unless the reader sorts
 * otherwise. Both lists are sorted by the server, from the sort the page
 * holds. Every member reads it; only an OWNER or ADMIN of the default
 * organization adds, syncs and deletes sources, which the server enforces as
 * well. Clicking a source filters the runs to it.
 */
export function BackupOverview() {
  const t = useTranslations("backupRuns");
  const tErrors = useTranslations("errors");
  const { data: meResponse } = useGetMe();
  const me = meResponse?.data;
  const canManage = isOrganizationAdmin(me, me?.defaultOrganizationId);

  const [sourceSort, setSourceSort] = useState<BackupSourceSort>(DEFAULT_BACKUP_SOURCE_SORT);
  const handleSourceSortChange = useCallback(
    (sortBy: string | null, sortDirection: BackupSortDirection | null) =>
      setSourceSort(
        sortBy && sortDirection ? { sortBy, sortDirection } : DEFAULT_BACKUP_SOURCE_SORT
      ),
    []
  );
  const sourcesQuery = useBackupSources(toBackupSourceListParams(sourceSort));
  const sources = useMemo((): BackupSource[] => sourcesQuery.data?.data ?? [], [sourcesQuery.data]);
  const sourceNames = useMemo(
    () => new Map(sources.map((source) => [source.id, source.name])),
    [sources]
  );

  const [filters, setFilters] = useState<BackupRunFilters>(DEFAULT_BACKUP_RUN_FILTERS);
  const updateFilters = useCallback(
    (patch: Partial<BackupRunFilters>) => setFilters((current) => ({ ...current, ...patch })),
    []
  );
  // Query keys hash by value, so a new object with the same values reads the same page.
  const runsQuery = useBackupRuns(toBackupRunListParams(filters));
  const runs = useMemo((): BackupRun[] => runsQuery.data?.data ?? [], [runsQuery.data]);
  const totalPages = runsQuery.data?.pagination?.totalPages ?? 0;
  const totalElements = runsQuery.data?.pagination?.totalElements ?? 0;

  // A narrower filter can leave the page past the last one; move to the last that exists.
  useEffect(() => {
    if (totalPages > 0 && filters.page > totalPages) updateFilters({ page: totalPages });
  }, [filters.page, totalPages, updateFilters]);

  const handleRunSortChange = useCallback(
    (sortBy: string | null, sortDirection: BackupSortDirection | null) =>
      updateFilters(
        sortBy && sortDirection
          ? { sortBy, sortDirection, page: 1 }
          : {
              sortBy: DEFAULT_BACKUP_RUN_SORT_BY,
              sortDirection: DEFAULT_BACKUP_RUN_SORT_DIRECTION,
              page: 1,
            }
      ),
    [updateFilters]
  );

  const { mutateAsync: syncSource } = useSyncBackupSource();
  const [syncingIds, setSyncingIds] = useState<ReadonlySet<string>>(() => new Set());
  const handleSync = useCallback(
    (source: BackupSource) => {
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
  const [isDeleteOpen, setIsDeleteOpen] = useState(false);
  // Kept after the dialog closes, so its closing animation still names the source.
  const [deleting, setDeleting] = useState<BackupSource | undefined>(undefined);
  const handleAdd = useCallback(() => setIsAddOpen(true), []);
  const handleDelete = useCallback((source: BackupSource) => {
    setDeleting(source);
    setIsDeleteOpen(true);
  }, []);
  const handleDeleted = useCallback(
    (source: BackupSource) => {
      if (filters.sourceId === source.id) updateFilters({ sourceId: null, page: 1 });
    },
    [filters.sourceId, updateFilters]
  );
  const handleSelectSource = useCallback(
    (source: BackupSource) => updateFilters({ sourceId: source.id, page: 1 }),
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

  const sourcesEmpty = (
    <EmptyState
      Icon={DatabaseBackup}
      title={t("sources.emptyTitle")}
      description={canManage ? t("sources.emptyAdmin") : t("sources.emptyMember")}
      action={canManage ? { label: t("add.open"), onClick: handleAdd } : undefined}
    />
  );

  const isNarrowed = Boolean(filters.sourceId || filters.kind);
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
          onClick={() => updateFilters({ sourceId: null, kind: null, page: 1 })}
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
      return <div className="kazan-grid-frame bg-card py-10">{sourcesEmpty}</div>;
    }
    return (
      <BackupSourceTable
        sources={sources}
        isLoading={sourcesQuery.isPending}
        canManage={canManage}
        syncingIds={syncingIds}
        selectedSourceId={filters.sourceId}
        sortBy={sourceSort.sortBy}
        sortDirection={sourceSort.sortDirection}
        onSortChange={handleSourceSortChange}
        emptyMessage={sourcesEmpty}
        onSelect={handleSelectSource}
        onSync={handleSync}
        onDelete={handleDelete}
      />
    );
  };

  return (
    <div className="mx-auto flex w-full max-w-6xl flex-col gap-6 px-4 py-6 sm:px-6 sm:py-8">
      <PageHeader title={t("title")} description={t("description")}>
        {canManage && (
          <Button size="sm" className="shrink-0" onClick={handleAdd}>
            <Plus className="h-4 w-4" />
            {t("add.open")}
          </Button>
        )}
      </PageHeader>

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
              value={filters.kind ?? ALL}
              onValueChange={(value) => {
                const kind = BackupRunKindSchema.safeParse(value);
                updateFilters({ kind: kind.success ? kind.data : null, page: 1 });
              }}
            >
              <SelectTrigger size="sm" className="w-40" aria-label={t("runs.filterKind")}>
                <SelectValue />
              </SelectTrigger>
              <SelectContent>
                <SelectItem value={ALL}>{t("runs.allKinds")}</SelectItem>
                {BACKUP_RUN_KINDS.map((kind) => (
                  <SelectItem key={kind} value={kind}>
                    {t(`kinds.${kind}`)}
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
            sourceNames={sourceNames}
            isLoading={runsQuery.isPending}
            pagination={pagination}
            sortBy={filters.sortBy}
            sortDirection={filters.sortDirection}
            onSortChange={handleRunSortChange}
            emptyMessage={runsEmpty}
          />
        )}
      </section>

      {canManage && (
        <>
          <BackupSourceDialog open={isAddOpen} onOpenChange={setIsAddOpen} />
          <BackupSourceDeleteDialog
            source={deleting}
            open={isDeleteOpen}
            onOpenChange={setIsDeleteOpen}
            onDeleted={handleDeleted}
          />
        </>
      )}
    </div>
  );
}
