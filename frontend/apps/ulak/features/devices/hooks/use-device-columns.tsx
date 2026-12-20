"use client";

import { useMemo } from "react";
import { useTranslations } from "next-intl";
import type { ColumnDef } from "@tanstack/react-table";
import { useDateFormat } from "@oba/shared/i18n/use-date-format";
import { Badge } from "@oba/ui/sky/badge";
import { DeviceSortHeader } from "../components/device-sort-header";
import type { DeviceListItem, DeviceSortBy, DeviceStatus, SortDirection } from "../schemas";

interface DeviceColumnsOptions {
  sortBy: DeviceSortBy;
  sortDirection: SortDirection;
  onSort: (field: DeviceSortBy) => void;
}

/** Healthy reads green, an unfinished enrollment amber, a Mac no longer managed grey. */
const STATUS_VARIANTS = {
  ENROLLED: "success",
  PENDING: "warning",
  UNENROLLED: "muted",
} as const satisfies Record<DeviceStatus, "success" | "warning" | "muted">;

/** The owner's name, or the email when the profile has no name. */
function ownerName(owner: NonNullable<DeviceListItem["owner"]>): string | null {
  const name = [owner.firstName, owner.lastName].filter(Boolean).join(" ").trim();
  return name || owner.email;
}

/**
 * The device table. Every column but the owner sorts on the server. A Mac
 * without an assigned owner shows the owner it reports as a suggestion, so an
 * admin sees whom to assign, and a value the Mac has not reported yet reads
 * as missing rather than empty.
 */
export function useDeviceColumns({ sortBy, sortDirection, onSort }: DeviceColumnsOptions) {
  const t = useTranslations("devices");
  const { formatDateTime } = useDateFormat();

  return useMemo<ColumnDef<DeviceListItem, unknown>[]>(() => {
    // The sorted column's label names its direction, which the arrow shows
    // only to sighted users, and what the next click does.
    const sortLabel = (field: DeviceSortBy, label: string) => {
      if (field !== sortBy) return t("sortBy", { column: label });
      return sortDirection === "asc"
        ? t("sortedAscending", { column: label })
        : t("sortedDescending", { column: label });
    };
    const header = (field: DeviceSortBy, label: string) => (
      <DeviceSortHeader
        label={label}
        field={field}
        sortBy={sortBy}
        sortDirection={sortDirection}
        sortLabel={sortLabel(field, label)}
        onSort={onSort}
      />
    );
    const missing = <span className="text-muted-foreground text-sm">{t("notReported")}</span>;

    return [
      {
        id: "serialNumber",
        header: () => header("serialNumber", t("columns.serialNumber")),
        cell: ({ row }) => (
          <span className="text-foreground font-mono text-sm font-medium">
            {row.original.serialNumber}
          </span>
        ),
      },
      {
        id: "name",
        header: () => header("name", t("columns.name")),
        cell: ({ row }) =>
          row.original.name ? (
            <span className="block max-w-[220px] truncate text-sm">{row.original.name}</span>
          ) : (
            missing
          ),
      },
      {
        id: "owner",
        header: t("columns.owner"),
        cell: ({ row }) => {
          const { owner, suggestedOwnerEmail } = row.original;
          if (owner) {
            return (
              <div className="flex max-w-[220px] flex-col">
                <span className="truncate text-sm">{ownerName(owner)}</span>
                {owner.email && ownerName(owner) !== owner.email && (
                  <span className="text-muted-foreground truncate text-xs">{owner.email}</span>
                )}
              </div>
            );
          }
          return (
            <span className="text-muted-foreground block max-w-[220px] truncate text-sm">
              {suggestedOwnerEmail
                ? t("suggestedOwner", { email: suggestedOwnerEmail })
                : t("unassigned")}
            </span>
          );
        },
      },
      {
        id: "model",
        header: () => header("model", t("columns.model")),
        cell: ({ row }) =>
          row.original.model ? <span className="text-sm">{row.original.model}</span> : missing,
      },
      {
        id: "osVersion",
        header: () => header("osVersion", t("columns.osVersion")),
        cell: ({ row }) =>
          row.original.osVersion ? (
            <span className="text-sm tabular-nums">{row.original.osVersion}</span>
          ) : (
            missing
          ),
      },
      {
        id: "status",
        header: () => header("status", t("columns.status")),
        cell: ({ row }) => (
          <Badge variant={STATUS_VARIANTS[row.original.status]}>
            {t(`statuses.${row.original.status}`)}
          </Badge>
        ),
      },
      {
        id: "lastCheckInAt",
        header: () => header("lastCheckInAt", t("columns.lastCheckIn")),
        cell: ({ row }) =>
          row.original.lastCheckInAt ? (
            <span className="text-sm whitespace-nowrap">
              {formatDateTime(row.original.lastCheckInAt)}
            </span>
          ) : (
            <span className="text-muted-foreground text-sm">{t("neverCheckedIn")}</span>
          ),
      },
    ];
  }, [t, formatDateTime, sortBy, sortDirection, onSort]);
}
