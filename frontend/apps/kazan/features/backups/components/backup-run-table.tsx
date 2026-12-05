"use client";

import { useMemo, type ReactNode } from "react";
import { useTranslations } from "next-intl";
import type { ColumnDef } from "@tanstack/react-table";
import { SenseyTable, type SenseyTablePaginationConfig } from "@oba/shared/components/sensey-table";
import { useDateFormat } from "@oba/shared/i18n/use-date-format";
import { useServerSorting, type BackupSortChangeHandler } from "../hooks/use-server-sorting";
import type { BackupRun, BackupSortDirection } from "../schemas";

interface BackupRunTableProps {
  runs: BackupRun[];
  /** Source names by id, for the source column. */
  sourceNames: ReadonlyMap<string, string>;
  isLoading: boolean;
  pagination: SenseyTablePaginationConfig;
  sortBy: string;
  sortDirection: BackupSortDirection;
  /** A null column restores the default order, newest first. */
  onSortChange: BackupSortChangeHandler;
  emptyMessage: ReactNode;
}

/**
 * One page of backup runs with the pager below. A column's id is the
 * server's `sortBy` value, so a header click sorts the whole list on the
 * server, not only the page in view; the source column has no server sort.
 */
export function BackupRunTable({
  runs,
  sourceNames,
  isLoading,
  pagination,
  sortBy,
  sortDirection,
  onSortChange,
  emptyMessage,
}: BackupRunTableProps) {
  const t = useTranslations("backupRuns");
  const dates = useDateFormat();
  const { sorting, onSortingChange } = useServerSorting(sortBy, sortDirection, onSortChange);

  const columns = useMemo<ColumnDef<BackupRun, unknown>[]>(
    () => [
      {
        id: "completedAt",
        accessorKey: "completedAt",
        header: t("runs.columns.completedAt"),
        size: 170,
        cell: ({ row }) => (
          <span className="text-foreground font-mono text-xs whitespace-nowrap tabular-nums">
            {dates.formatDateTime(row.original.completedAt)}
          </span>
        ),
      },
      {
        id: "source",
        header: t("runs.columns.source"),
        size: 200,
        enableSorting: false,
        cell: ({ row }) => (
          <span className="text-foreground block truncate text-sm">
            {sourceNames.get(row.original.sourceId) ?? t("runs.unknownSource")}
          </span>
        ),
      },
      {
        id: "kind",
        accessorKey: "kind",
        header: t("runs.columns.kind"),
        size: 120,
        cell: ({ row }) => (
          <span className="kazan-grid-chip">{t(`kinds.${row.original.kind}`)}</span>
        ),
      },
      {
        id: "externalName",
        accessorKey: "externalName",
        header: t("runs.columns.name"),
        meta: { flex: true },
        cell: ({ row }) => (
          <span
            className="text-muted-foreground block truncate font-mono text-xs"
            title={row.original.externalName}
          >
            {row.original.externalName}
          </span>
        ),
      },
    ],
    [t, dates, sourceNames]
  );

  return (
    <SenseyTable<BackupRun>
      columns={columns}
      data={runs}
      pagination={pagination}
      sorting={sorting}
      onSortingChange={onSortingChange}
      isLoading={isLoading}
      emptyMessage={emptyMessage}
      virtualized={false}
      enableColumnResizing={false}
      getRowId={(row) => row.id}
    />
  );
}
