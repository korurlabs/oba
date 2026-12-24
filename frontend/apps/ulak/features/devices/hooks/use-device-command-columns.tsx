"use client";

import { useMemo } from "react";
import { useTranslations } from "next-intl";
import type { ColumnDef } from "@tanstack/react-table";
import { useDateFormat } from "@oba/shared/i18n/use-date-format";
import { Badge } from "@oba/ui/sky/badge";
import { DeviceCommandErrors } from "../components/device-command-errors";
import { DeviceSortHeader } from "../components/device-sort-header";
import { ownerName } from "../lib/device-owner";
import { COMMAND_STATUS_VARIANTS } from "../lib/device-status";
import type { DeviceCommand, DeviceCommandSortBy, SortDirection } from "../schemas";

interface DeviceCommandColumnsOptions {
  sortBy: DeviceCommandSortBy;
  sortDirection: SortDirection;
  onSort: (field: DeviceCommandSortBy) => void;
}

/**
 * The command history table. Every column but the errors and the requester
 * sorts on the server. The errors column shows Apple's domain and code of each
 * error the Mac reported. A command Ulak queued on its own names Ulak as its requester, and a
 * time the command has not reached yet reads as a dash.
 */
export function useDeviceCommandColumns({
  sortBy,
  sortDirection,
  onSort,
}: DeviceCommandColumnsOptions) {
  const t = useTranslations("devices");
  const { formatDateTime } = useDateFormat();

  return useMemo<ColumnDef<DeviceCommand, unknown>[]>(() => {
    const sortLabel = (field: DeviceCommandSortBy, label: string) => {
      if (field !== sortBy) return t("sortBy", { column: label });
      return sortDirection === "asc"
        ? t("sortedAscending", { column: label })
        : t("sortedDescending", { column: label });
    };
    const header = (field: DeviceCommandSortBy, label: string) => (
      <DeviceSortHeader
        label={label}
        field={field}
        sortBy={sortBy}
        sortDirection={sortDirection}
        sortLabel={sortLabel(field, label)}
        onSort={onSort}
      />
    );
    const time = (value: string | null) =>
      value ? (
        <span className="text-sm whitespace-nowrap">{formatDateTime(value)}</span>
      ) : (
        <span className="text-muted-foreground text-sm">-</span>
      );

    return [
      {
        id: "requestType",
        header: () => header("requestType", t("commands.columns.requestType")),
        cell: ({ row }) => (
          <span className="text-sm">{t(`commands.types.${row.original.requestType}`)}</span>
        ),
      },
      {
        id: "status",
        header: () => header("status", t("commands.columns.status")),
        cell: ({ row }) => (
          <div className="flex items-center gap-2">
            <Badge variant={COMMAND_STATUS_VARIANTS[row.original.status]}>
              {t(`commands.statuses.${row.original.status}`)}
            </Badge>
            {row.original.errorReported && (
              <Badge variant="error">{t("commands.errorReported")}</Badge>
            )}
          </div>
        ),
      },
      {
        id: "errorCodes",
        header: t("commands.columns.errorCodes"),
        cell: ({ row }) => <DeviceCommandErrors errors={row.original.errorCodes} />,
      },
      {
        id: "requestedBy",
        header: t("commands.columns.requestedBy"),
        cell: ({ row }) => {
          const requester = row.original.requestedBy;
          return (
            <span className="block max-w-[220px] truncate text-sm">
              {requester ? ownerName(requester) : t("commands.requestedBySystem")}
            </span>
          );
        },
      },
      {
        id: "createdAt",
        header: () => header("createdAt", t("commands.columns.createdAt")),
        cell: ({ row }) => time(row.original.createdAt),
      },
      {
        id: "sentAt",
        header: () => header("sentAt", t("commands.columns.sentAt")),
        cell: ({ row }) => time(row.original.sentAt),
      },
      {
        id: "completedAt",
        header: () => header("completedAt", t("commands.columns.completedAt")),
        cell: ({ row }) => time(row.original.completedAt),
      },
    ];
  }, [t, formatDateTime, sortBy, sortDirection, onSort]);
}
