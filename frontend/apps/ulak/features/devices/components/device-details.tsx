"use client";

import { useTranslations } from "next-intl";
import type { ReactNode } from "react";
import { useDateFormat } from "@oba/shared/i18n/use-date-format";
import { Badge } from "@oba/ui/sky/badge";
import { ownerName } from "../lib/device-owner";
import { DEVICE_STATUS_VARIANTS } from "../lib/device-status";
import type { DeviceDetail } from "../schemas";

/**
 * What the Mac is and where it stands: its identity and inventory, its owner
 * or the owner it reports, its status, last check-in and the identity it
 * answers under now with the end of that certificate. A macOS version below
 * the organization's minimum is flagged next to the version. A value the Mac has not
 * reported yet reads as missing rather than empty.
 */
export function DeviceDetails({
  device,
  ownerAction,
}: {
  device: DeviceDetail;
  ownerAction?: ReactNode;
}) {
  const t = useTranslations("devices");
  const { formatDateTime, formatDate } = useDateFormat();
  const reported = (value: string | null) =>
    value ?? <span className="text-muted-foreground">{t("notReported")}</span>;
  const enrollment = device.activeEnrollment;
  const owner = device.owner;

  return (
    <section className="flex flex-col gap-3" aria-labelledby="device-details-title">
      <h2 id="device-details-title" className="text-base font-medium">
        {t("detail.detailsTitle")}
      </h2>
      <dl className="grid grid-cols-[max-content_1fr] gap-x-4 gap-y-2 text-sm">
        <dt className="text-muted-foreground">{t("columns.serialNumber")}</dt>
        <dd className="font-mono">{device.serialNumber}</dd>
        <dt className="text-muted-foreground">{t("columns.name")}</dt>
        <dd>{reported(device.name)}</dd>
        <dt className="text-muted-foreground">{t("columns.model")}</dt>
        <dd>{reported(device.model)}</dd>
        <dt className="text-muted-foreground">{t("columns.osVersion")}</dt>
        <dd className="flex flex-wrap items-center gap-2 tabular-nums">
          <span>
            {device.osVersion
              ? device.osBuild
                ? t("detail.osVersionBuild", { version: device.osVersion, build: device.osBuild })
                : device.osVersion
              : reported(null)}
          </span>
          {device.belowMinimumMacos === true && (
            <Badge variant="warning">{t("detail.belowMinimumMacos")}</Badge>
          )}
        </dd>
        <dt className="text-muted-foreground">{t("columns.owner")}</dt>
        <dd className="flex flex-wrap items-center gap-2">
          <span>
            {owner
              ? ownerName(owner)
              : device.suggestedOwnerEmail
                ? t("suggestedOwner", { email: device.suggestedOwnerEmail })
                : t("unassigned")}
          </span>
          {ownerAction}
        </dd>
        <dt className="text-muted-foreground">{t("columns.status")}</dt>
        <dd>
          <Badge variant={DEVICE_STATUS_VARIANTS[device.status]}>
            {t(`statuses.${device.status}`)}
          </Badge>
        </dd>
        <dt className="text-muted-foreground">{t("columns.lastCheckIn")}</dt>
        <dd>{device.lastCheckInAt ? formatDateTime(device.lastCheckInAt) : t("neverCheckedIn")}</dd>
        <dt className="text-muted-foreground">{t("detail.enrollment")}</dt>
        <dd>
          {enrollment
            ? enrollment.enrolledAt
              ? t("detail.enrolledAt", { date: formatDateTime(enrollment.enrolledAt) })
              : t("detail.enrollmentActive")
            : t("detail.noEnrollment")}
          {enrollment?.awaitingConfiguration && (
            <span className="text-muted-foreground"> {t("detail.awaitingConfiguration")}</span>
          )}
        </dd>
        {enrollment && (
          <>
            <dt className="text-muted-foreground">{t("detail.certificateNotAfter")}</dt>
            <dd>{formatDate(enrollment.certificateNotAfter)}</dd>
          </>
        )}
        <dt className="text-muted-foreground">{t("detail.firstSeen")}</dt>
        <dd>{formatDateTime(device.createdAt)}</dd>
      </dl>
    </section>
  );
}
