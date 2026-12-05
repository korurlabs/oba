"use client";

import { useMemo, type ReactNode } from "react";
import { useTranslations } from "next-intl";
import type { ColumnDef } from "@tanstack/react-table";
import { SenseyTable, type SenseyTablePaginationConfig } from "@oba/shared/components/sensey-table";
import { useDateFormat } from "@oba/shared/i18n/use-date-format";
import type { BackupRun } from "../schemas";

interface BackupRunTableProps {
  runs: BackupRun[];
  /** Source names by id, for the source column. */
  sourceNames: ReadonlyMap<string, string>;
  isLoading: boolean;
  pagination: SenseyTablePaginationConfig;
  emptyMessage: ReactNode;
}

/** One page of backup runs, newest first, with the pager below. */
export function BackupRunTable({
  runs,
  sourceNames,
  isLoading,
  pagination,
  emptyMessage,
}: BackupRunTableProps) {
  const t = useTranslations("backupRuns");
  const dates = useDateFormat();

  const columns = useMemo<ColumnDef<BackupRun, unknown>[]>(
    () => [
      {
        id: "completedAt",
        header: t("runs.columns.completedAt"),
        size: 170,
        enableSorting: false,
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
        header: t("runs.columns.kind"),
        size: 120,
        enableSorting: false,
        cell: ({ row }) => (
          <span className="kazan-grid-chip">{t(`kinds.${row.original.kind}`)}</span>
        ),
      },
      {
        id: "externalName",
        header: t("runs.columns.name"),
        meta: { flex: true },
        enableSorting: false,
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
      isLoading={isLoading}
      emptyMessage={emptyMessage}
      virtualized={false}
      enableColumnResizing={false}
      getRowId={(row) => row.id}
    />
  );
}
