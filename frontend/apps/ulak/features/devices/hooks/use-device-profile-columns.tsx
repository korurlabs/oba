"use client";

import { useMemo } from "react";
import { useTranslations } from "next-intl";
import type { ColumnDef } from "@tanstack/react-table";
import { useDateFormat } from "@oba/shared/i18n/use-date-format";
import { Badge } from "@oba/ui/sky/badge";
import { PROFILE_STATE_VARIANTS } from "../lib/device-status";
import type { DeviceProfileStatus } from "../schemas";

/**
 * The profile status table of a Mac. The API answers the rows by name and in
 * full, so no column sorts. A value the Mac or Ulak has not given yet reads as
 * a dash.
 */
export function useDeviceProfileColumns() {
  const t = useTranslations("devices");
  const { formatDateTime } = useDateFormat();

  return useMemo<ColumnDef<DeviceProfileStatus, unknown>[]>(() => {
    const dash = <span className="text-muted-foreground text-sm">-</span>;
    // The version Ulak confirmed on the Mac, read against the profile's current one.
    // A profile the Mac's report lacks is not installed, even when Ulak confirmed a
    // version earlier: the API keeps that version until Ulak itself removes the
    // profile, so a profile taken off the Mac another way still carries it. A listed
    // but unconfirmed profile, or a Mac that has not reported yet, says nothing
    // about what is installed.
    const versionLabel = ({ installedVersion, version, state }: DeviceProfileStatus) => {
      if (state === "MISSING") return t("profiles.versionNotInstalled", { version });
      if (installedVersion === null) return t("profiles.versionNotConfirmed", { version });
      if (installedVersion === version) return t("profiles.versionCurrent", { version });
      return t("profiles.versionInstalled", { installed: installedVersion, version });
    };

    return [
      {
        id: "displayName",
        header: t("profiles.columns.displayName"),
        cell: ({ row }) => (
          <div className="flex max-w-[320px] flex-col">
            <span className="truncate text-sm">{row.original.displayName}</span>
            <span className="text-muted-foreground truncate font-mono text-xs">
              {row.original.identifier}
            </span>
          </div>
        ),
      },
      {
        id: "state",
        header: t("profiles.columns.state"),
        cell: ({ row }) => (
          <Badge variant={PROFILE_STATE_VARIANTS[row.original.state]}>
            {t(`profiles.states.${row.original.state}`)}
          </Badge>
        ),
      },
      {
        id: "version",
        header: t("profiles.columns.version"),
        cell: ({ row }) => (
          <span className="text-sm whitespace-nowrap">{versionLabel(row.original)}</span>
        ),
      },
      {
        id: "installStatus",
        header: t("profiles.columns.installStatus"),
        cell: ({ row }) =>
          row.original.installStatus ? (
            <span className="text-sm">
              {t(`profiles.installStatuses.${row.original.installStatus}`)}
            </span>
          ) : (
            dash
          ),
      },
      {
        id: "reportedAt",
        header: t("profiles.columns.reportedAt"),
        cell: ({ row }) =>
          row.original.reportedAt ? (
            <span className="text-sm whitespace-nowrap">
              {formatDateTime(row.original.reportedAt)}
            </span>
          ) : (
            dash
          ),
      },
    ];
  }, [t, formatDateTime]);
}
