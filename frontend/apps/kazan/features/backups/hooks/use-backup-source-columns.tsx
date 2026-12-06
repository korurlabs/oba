"use client";

import { useCallback, useMemo } from "react";
import { useTranslations } from "next-intl";
import { Loader2, RefreshCw, Trash2 } from "lucide-react";
import type { ColumnDef } from "@tanstack/react-table";
import { useDateFormat } from "@oba/shared/i18n/use-date-format";
import { Button } from "@/components/ui/button";
import { BackupStatusChip } from "../components/backup-status-chip";
import { backupErrorKeyOfCode } from "../lib/backup-errors";
import { geoRedundantKey } from "../lib/backup-status";
import { BackupSourceStatus, type BackupSource } from "../schemas";

interface BackupSourceColumnsOptions {
  /** True for an organization OWNER or ADMIN, the only roles the server lets sync and delete. */
  canManage: boolean;
  /** The sources whose sync is running; their sync button spins and waits. */
  syncingIds: ReadonlySet<string>;
  onSync: (source: BackupSource) => void;
  onDelete: (source: BackupSource) => void;
}

/**
 * Columns of the source table. A column's id is the server's `sortBy` value,
 * so a header click asks the server for the new order; the earliest restore
 * and geo-redundancy columns have no server sort and are not sortable. The
 * last error of a failing source is a code from the server and shows as
 * plain text, with its sentence on hover when the code is known.
 */
export function useBackupSourceColumns({
  canManage,
  syncingIds,
  onSync,
  onDelete,
}: BackupSourceColumnsOptions) {
  const t = useTranslations("backupRuns");
  const dates = useDateFormat();
  const lastErrorHint = useCallback(
    (code: string) => {
      const key = backupErrorKeyOfCode(code);
      return key ? t(`errors.${key}`) : code;
    },
    [t]
  );

  return useMemo<ColumnDef<BackupSource, unknown>[]>(() => {
    const time = (value: string | null, emptyLabel: string) =>
      value ? (
        <span className="text-muted-foreground font-mono text-xs whitespace-nowrap tabular-nums">
          {dates.formatDateTime(value)}
        </span>
      ) : (
        <span className="text-muted-foreground text-xs">{emptyLabel}</span>
      );

    const base: ColumnDef<BackupSource, unknown>[] = [
      {
        id: "name",
        accessorKey: "name",
        header: t("sources.columns.name"),
        meta: { flex: true },
        cell: ({ row }) => (
          <div className="flex min-w-0 flex-col gap-0.5 py-1">
            <span className="text-foreground truncate text-sm font-medium">
              {row.original.name}
            </span>
            <span className="text-muted-foreground truncate font-mono text-xs">
              {row.original.serverName}
            </span>
          </div>
        ),
      },
      {
        id: "status",
        accessorKey: "status",
        header: t("sources.columns.status"),
        size: 170,
        cell: ({ row }) => (
          <div className="flex min-w-0 flex-col items-start gap-1 py-1">
            <BackupStatusChip status={row.original.status} />
            {row.original.status === BackupSourceStatus.FAILING && row.original.lastError && (
              <span
                className="text-destructive block max-w-full truncate font-mono text-[11px]"
                title={lastErrorHint(row.original.lastError)}
              >
                {row.original.lastError}
              </span>
            )}
          </div>
        ),
      },
      {
        id: "lastBackupAt",
        accessorKey: "lastBackupAt",
        header: t("sources.columns.lastBackup"),
        size: 150,
        cell: ({ row }) => time(row.original.lastBackupAt, t("sources.never")),
      },
      {
        id: "earliestRestoreAt",
        header: t("sources.columns.earliestRestore"),
        size: 150,
        enableSorting: false,
        cell: ({ row }) => time(row.original.earliestRestoreAt, "—"),
      },
      {
        id: "retentionDays",
        accessorKey: "retentionDays",
        header: t("sources.columns.retention"),
        size: 100,
        cell: ({ row }) => (
          <span className="text-muted-foreground text-xs whitespace-nowrap">
            {row.original.retentionDays === null
              ? "—"
              : t("sources.retentionDays", { count: row.original.retentionDays })}
          </span>
        ),
      },
      {
        id: "geoRedundant",
        header: t("sources.columns.geoRedundant"),
        size: 100,
        enableSorting: false,
        cell: ({ row }) => {
          const key = geoRedundantKey(row.original.geoRedundant);
          return (
            <span className="text-muted-foreground text-xs">{key ? t(`sources.${key}`) : "—"}</span>
          );
        },
      },
      {
        id: "lastSyncedAt",
        accessorKey: "lastSyncedAt",
        header: t("sources.columns.lastSynced"),
        size: 150,
        cell: ({ row }) => time(row.original.lastSyncedAt, t("sources.never")),
      },
    ];
    if (!canManage) return base;
    return [
      ...base,
      {
        id: "actions",
        header: () => <span className="sr-only">{t("sources.columns.actions")}</span>,
        size: 84,
        enableSorting: false,
        cell: ({ row }) => {
          const isSyncing = syncingIds.has(row.original.id);
          return (
            // A click on a button must not also filter the runs to the row.
            <div
              className="flex items-center justify-end gap-1"
              onClick={(event) => event.stopPropagation()}
            >
              <Button
                variant="ghost"
                size="icon-sm"
                aria-label={`${t("sources.sync")}: ${row.original.name}`}
                title={t("sources.sync")}
                aria-busy={isSyncing}
                disabled={isSyncing}
                onClick={() => onSync(row.original)}
              >
                {isSyncing ? (
                  <Loader2 className="h-4 w-4 animate-spin" />
                ) : (
                  <RefreshCw className="h-4 w-4" />
                )}
              </Button>
              <Button
                variant="ghost"
                size="icon-sm"
                aria-label={`${t("sources.delete")}: ${row.original.name}`}
                title={t("sources.delete")}
                className="text-destructive hover:text-destructive hover:[&_svg]:text-destructive"
                onClick={() => onDelete(row.original)}
              >
                <Trash2 className="h-4 w-4" />
              </Button>
            </div>
          );
        },
      },
    ];
  }, [t, dates, lastErrorHint, canManage, syncingIds, onSync, onDelete]);
}
