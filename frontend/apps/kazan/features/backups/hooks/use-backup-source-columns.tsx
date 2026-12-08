"use client";

import { useCallback, useMemo } from "react";
import { useTranslations } from "next-intl";
import { Loader2, RefreshCw } from "lucide-react";
import type { ColumnDef } from "@tanstack/react-table";
import { useDateFormat } from "@oba/shared/i18n/use-date-format";
import { Link } from "@oba/shared/libs/i18n/navigation";
import { Button } from "@/components/ui/button";
import { BackupStatusChip } from "../components/backup-status-chip";
import { backupErrorKeyOfCode } from "../lib/backup-errors";
import { backupStatusReasonKey, isStorageBlobSource } from "../lib/backup-status";
import { BackupSourceStatus, type BackupSourceListResponse } from "../schemas";
import { useBackupSourceTypeLine } from "./use-backup-run-columns";

interface BackupSourceColumnsOptions {
  /** True for an organization OWNER or ADMIN, the only roles the server lets check a source. */
  canManage: boolean;
  /** The sources whose check is running; their button spins and waits. */
  syncingIds: ReadonlySet<string>;
  onSync: (source: BackupSourceListResponse) => void;
}

/**
 * Columns of the source table. A column's id is the server's `sortBy` value,
 * so a header click asks the server for the new order; the protection column
 * sorts by how long each copy is kept. The name opens the source's own page.
 * The last error of a source Kazan could not check is a code from the server
 * and shows as plain text, with its sentence on hover when the code is known.
 */
export function useBackupSourceColumns({
  canManage,
  syncingIds,
  onSync,
}: BackupSourceColumnsOptions) {
  const t = useTranslations("backupRuns");
  const dates = useDateFormat();
  const typeLine = useBackupSourceTypeLine();
  const lastErrorHint = useCallback(
    (code: string) => {
      const key = backupErrorKeyOfCode(code);
      return key ? t(`errors.${key}`) : code;
    },
    [t]
  );
  const protectionSummary = useCallback(
    (source: BackupSourceListResponse) => {
      if (source.retentionDays === null) return t("notKnown");
      if (isStorageBlobSource(source)) {
        return t("sources.protection.storageBlob", {
          period: source.schedulePeriod ?? "other",
          days: source.retentionDays,
        });
      }
      return t("sources.protection.postgres", { days: source.retentionDays });
    },
    [t]
  );

  return useMemo<ColumnDef<BackupSourceListResponse, unknown>[]>(() => {
    const time = (value: string | null, emptyLabel: string) =>
      value ? (
        <span className="text-foreground text-sm whitespace-nowrap tabular-nums">
          {dates.formatDateTime(value)}
        </span>
      ) : (
        <span className="text-muted-foreground text-sm">{emptyLabel}</span>
      );

    const base: ColumnDef<BackupSourceListResponse, unknown>[] = [
      {
        id: "name",
        accessorKey: "name",
        header: t("sources.columns.name"),
        meta: { flex: true },
        cell: ({ row }) => (
          <div className="flex min-w-0 flex-col gap-0.5 py-1">
            <Link
              href={`/backup-runs/${row.original.id}`}
              className="text-primary truncate text-sm font-semibold hover:underline"
            >
              {row.original.name}
            </Link>
            <span className="text-muted-foreground truncate text-xs">{typeLine(row.original)}</span>
          </div>
        ),
      },
      {
        id: "status",
        accessorKey: "status",
        header: t("sources.columns.status"),
        size: 220,
        cell: ({ row }) => (
          <div className="flex min-w-0 flex-col items-start gap-1 py-1">
            <BackupStatusChip status={row.original.status} />
            <span className="text-muted-foreground text-xs">
              {t(backupStatusReasonKey(row.original.statusReason))}
            </span>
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
        size: 170,
        cell: ({ row }) => time(row.original.lastBackupAt, t("sources.never")),
      },
      {
        id: "retentionDays",
        accessorKey: "retentionDays",
        header: t("sources.columns.protection"),
        size: 190,
        cell: ({ row }) => (
          <span className="text-foreground text-sm">{protectionSummary(row.original)}</span>
        ),
      },
      {
        id: "lastSyncedAt",
        accessorKey: "lastSyncedAt",
        header: t("sources.columns.lastChecked"),
        size: 160,
        cell: ({ row }) => time(row.original.lastSyncedAt, t("sources.never")),
      },
    ];
    if (!canManage) return base;
    return [
      ...base,
      {
        id: "actions",
        header: () => <span className="sr-only">{t("sources.columns.actions")}</span>,
        size: 160,
        enableSorting: false,
        cell: ({ row }) => {
          const isSyncing = syncingIds.has(row.original.id);
          return (
            <div className="flex items-center justify-end">
              <Button
                variant="ghost"
                size="sm"
                className="text-primary gap-1.5"
                aria-label={`${t("sources.sync")}: ${row.original.name}`}
                aria-busy={isSyncing}
                disabled={isSyncing}
                onClick={() => onSync(row.original)}
              >
                {isSyncing ? (
                  <Loader2 className="h-4 w-4 animate-spin" />
                ) : (
                  <RefreshCw className="h-4 w-4" />
                )}
                {t("sources.sync")}
              </Button>
            </div>
          );
        },
      },
    ];
  }, [t, dates, typeLine, lastErrorHint, protectionSummary, canManage, syncingIds, onSync]);
}
