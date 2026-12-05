"use client";

import { useMemo } from "react";
import { useTranslations } from "next-intl";
import type { ColumnDef } from "@tanstack/react-table";
import { useDateFormat } from "@oba/shared/i18n/use-date-format";
import type { BackupRun } from "../schemas";

interface BackupRunColumnsOptions {
  /** Source names by id, for the source column. */
  sourceNames: ReadonlyMap<string, string>;
}

/**
 * Columns of the run table. A column's id is the server's `sortBy` value, so
 * a header click sorts the whole list on the server, not only the page in
 * view; the source column has no server sort and is not sortable.
 */
export function useBackupRunColumns({ sourceNames }: BackupRunColumnsOptions) {
  const t = useTranslations("backupRuns");
  const dates = useDateFormat();

  return useMemo<ColumnDef<BackupRun, unknown>[]>(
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
}
