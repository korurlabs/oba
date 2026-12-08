"use client";

import { useCallback, useMemo } from "react";
import { useTranslations } from "next-intl";
import type { ColumnDef } from "@tanstack/react-table";
import { useDateFormat } from "@oba/shared/i18n/use-date-format";
import { BackupRunStatusCell } from "../components/backup-run-status";
import { backupSystemTypeKey, isStorageBlobSource } from "../lib/backup-status";
import type { BackupRunListResponse, BackupSourceListResponse } from "../schemas";

/**
 * Which runs the table lists: `all` shows the runs of every source with what
 * each backed up and where the copy went; `source` shows the runs of one
 * source, whose page already names it, with their timing and Azure's job.
 */
export type BackupRunColumnsVariant = "all" | "source";

interface BackupRunColumnsOptions {
  variant: BackupRunColumnsVariant;
  /** The sources by id, for what each run backed up and where it was copied. */
  sources: ReadonlyMap<string, BackupSourceListResponse>;
}

const SECONDS_PER_MINUTE = 60;
const SECONDS_PER_HOUR = 3600;

/**
 * The type line of a source, as on the source list: "PostgreSQL database", or
 * "File storage · 5 containers" once Azure listed the containers.
 */
export function useBackupSourceTypeLine() {
  const t = useTranslations("backupRuns");
  return useCallback(
    (source: Pick<BackupSourceListResponse, "system" | "containerCount">) => {
      const type = t(backupSystemTypeKey(source.system));
      if (source.containerCount === null) return type;
      return t("sources.typeWithContainers", { type, count: source.containerCount });
    },
    [t]
  );
}

/**
 * Columns of the run table. A column's id is the server's `sortBy` value, so
 * a header click sorts the whole list on the server, not only the page in
 * view. What was backed up and where it was copied come from the source
 * list, which the server does not sort runs by, so those columns are not
 * sortable; neither is the duration.
 */
export function useBackupRunColumns({ variant, sources }: BackupRunColumnsOptions) {
  const t = useTranslations("backupRuns");
  const dates = useDateFormat();
  const typeLine = useBackupSourceTypeLine();

  const formatDuration = useCallback(
    (seconds: number) => {
      if (seconds < SECONDS_PER_MINUTE) return t("runs.duration.seconds", { count: seconds });
      if (seconds < SECONDS_PER_HOUR) {
        return t("runs.duration.minutes", { count: Math.round(seconds / SECONDS_PER_MINUTE) });
      }
      return t("runs.duration.hours", {
        hours: Math.floor(seconds / SECONDS_PER_HOUR),
        minutes: Math.round((seconds % SECONDS_PER_HOUR) / SECONDS_PER_MINUTE),
      });
    },
    [t]
  );

  return useMemo<ColumnDef<BackupRunListResponse, unknown>[]>(() => {
    const time = (value: string | null) =>
      value ? (
        <span className="text-foreground text-sm whitespace-nowrap tabular-nums">
          {dates.formatDateTime(value)}
        </span>
      ) : (
        <span className="text-muted-foreground text-sm">{t("notKnown")}</span>
      );

    const startedAt: ColumnDef<BackupRunListResponse, unknown> = {
      id: "startedAt",
      accessorKey: "startedAt",
      header: t("runs.columns.started"),
      size: 160,
      cell: ({ row }) => time(row.original.startedAt),
    };
    const startedBy: ColumnDef<BackupRunListResponse, unknown> = {
      id: "startedBy",
      accessorKey: "startedBy",
      header: t("runs.columns.startedBy"),
      size: 150,
      cell: ({ row }) => (
        <span className="text-foreground text-sm">{t(`startedBy.${row.original.startedBy}`)}</span>
      ),
    };
    const status: ColumnDef<BackupRunListResponse, unknown> = {
      id: "status",
      accessorKey: "status",
      header: t("runs.columns.status"),
      size: 220,
      cell: ({ row }) => <BackupRunStatusCell run={row.original} />,
    };

    if (variant === "source") {
      return [
        startedAt,
        {
          id: "finishedAt",
          accessorKey: "finishedAt",
          header: t("runs.columns.finished"),
          size: 160,
          cell: ({ row }) => time(row.original.finishedAt),
        },
        {
          id: "duration",
          header: t("runs.columns.duration"),
          size: 100,
          enableSorting: false,
          cell: ({ row }) => (
            <span className="text-foreground text-sm whitespace-nowrap">
              {row.original.durationSeconds === null
                ? t("notKnown")
                : formatDuration(row.original.durationSeconds)}
            </span>
          ),
        },
        startedBy,
        status,
        {
          id: "externalName",
          accessorKey: "externalName",
          header: t("runs.columns.azureJob"),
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
      ];
    }

    return [
      startedAt,
      {
        id: "source",
        header: t("runs.columns.source"),
        meta: { flex: true },
        enableSorting: false,
        cell: ({ row }) => {
          const source = sources.get(row.original.sourceId);
          if (!source) {
            return (
              <span className="text-muted-foreground block truncate text-sm">
                {t("runs.unknownSource")}
              </span>
            );
          }
          return (
            <div className="flex min-w-0 flex-col gap-0.5">
              <span className="text-foreground truncate text-sm font-semibold">{source.name}</span>
              <span className="text-muted-foreground truncate text-xs">{typeLine(source)}</span>
            </div>
          );
        },
      },
      {
        id: "copiedTo",
        header: t("runs.columns.copiedTo"),
        size: 220,
        enableSorting: false,
        cell: ({ row }) => {
          const source = sources.get(row.original.sourceId);
          if (!source) {
            return <span className="text-muted-foreground text-sm">{t("notKnown")}</span>;
          }
          // A storage account is copied into its backup vault; a PostgreSQL
          // server's backups stay in storage Azure manages for the server.
          const isVaultCopy = isStorageBlobSource(source);
          const place = isVaultCopy
            ? (source.vaultName ?? t("runs.copiedTo.vault"))
            : t("runs.copiedTo.azureStorage");
          const detail = isVaultCopy
            ? t("runs.copiedTo.vault")
            : t("runs.copiedTo.azureStorageDetail");
          return (
            <div className="flex min-w-0 flex-col gap-0.5">
              <span className="text-foreground truncate text-sm">{place}</span>
              {place !== detail && (
                <span className="text-muted-foreground truncate text-xs">{detail}</span>
              )}
            </div>
          );
        },
      },
      startedBy,
      status,
    ];
  }, [t, dates, variant, sources, typeLine, formatDuration]);
}
