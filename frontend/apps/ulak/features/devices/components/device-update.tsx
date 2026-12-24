"use client";

import { useLocale, useTranslations } from "next-intl";
import { useDateFormat } from "@oba/shared/i18n/use-date-format";
import { formatDateOnly } from "@oba/shared/lib/date-only";
import { Badge } from "@oba/ui/sky/badge";
import { summarizeUpdate, UPDATE_SUMMARY_VARIANTS } from "../lib/device-update";
import type { DeviceStatus, DeviceUpdate as DeviceUpdateState } from "../schemas";

/** Apple's install states with a name of their own; any other is shown as Apple wrote it. */
const NAMED_INSTALL_STATES: ReadonlySet<string> = new Set([
  "none",
  "downloading",
  "prepared",
  "installing",
  "failed",
]);

interface DeviceUpdateProps {
  update: DeviceUpdateState | null;
  /** The macOS version the Mac runs, to tell whether it already meets the target. */
  osVersion: string | null;
  /** Only an enrolled Mac is held to the organization's update. */
  status: DeviceStatus;
}

/**
 * The one-line verdict on a Mac's update state, shared by the device table
 * and the device page so both read the same. The deadline is a calendar day
 * and is shown as that day for every viewer.
 */
export function DeviceUpdateBadge({ update, osVersion, status }: DeviceUpdateProps) {
  const t = useTranslations("devices.update.summary");
  const locale = useLocale();
  const summary = summarizeUpdate(update, osVersion, status);

  const label = (() => {
    switch (summary.kind) {
      case "downloading":
        return summary.version
          ? t("downloading", { version: summary.version })
          : t("downloadingNoVersion");
      case "installing":
        return summary.version
          ? t("installing", { version: summary.version })
          : t("installingNoVersion");
      case "due":
        return t("due", { date: formatDateOnly(summary.deadlineDay, locale) });
      case "available":
        return t("available", { version: summary.version });
      case "reported":
        return summary.installState;
      default:
        return t(summary.kind);
    }
  })();

  return (
    <Badge variant={UPDATE_SUMMARY_VARIANTS[summary.kind]} className="whitespace-nowrap">
      {label}
    </Badge>
  );
}

/**
 * The Mac's software update state: the verdict, the install state and the
 * pending version it last reported, the version and deadline day the
 * organization enforces, and when Ulak read the report in the viewer's zone.
 * Before the Mac reports anything and while no update is enforced, the
 * section says so instead of showing empty values.
 */
export function DeviceUpdate({ update, osVersion, status }: DeviceUpdateProps) {
  const t = useTranslations("devices.update");
  const locale = useLocale();
  const { formatDateTime } = useDateFormat();

  const muted = (text: string) => <span className="text-muted-foreground">{text}</span>;
  const installState = update?.installState ?? null;

  return (
    <section className="flex flex-col gap-3" aria-labelledby="device-update-title">
      <h2 id="device-update-title" className="text-base font-medium">
        {t("title")}
      </h2>
      {update ? (
        <dl className="grid grid-cols-[max-content_1fr] gap-x-4 gap-y-2 text-sm">
          <dt className="text-muted-foreground">{t("state")}</dt>
          <dd>
            <DeviceUpdateBadge update={update} osVersion={osVersion} status={status} />
          </dd>
          <dt className="text-muted-foreground">{t("installState")}</dt>
          <dd>
            {installState === null
              ? muted(t("notReportedValue"))
              : NAMED_INSTALL_STATES.has(installState)
                ? t(`installStates.${installState}`)
                : installState}
          </dd>
          <dt className="text-muted-foreground">{t("pendingVersion")}</dt>
          <dd className="tabular-nums">{update.pendingVersion ?? muted(t("none"))}</dd>
          <dt className="text-muted-foreground">{t("targetVersion")}</dt>
          <dd className="tabular-nums">{update.targetVersion ?? muted(t("notEnforced"))}</dd>
          <dt className="text-muted-foreground">{t("deadline")}</dt>
          <dd>
            {update.deadlineDay
              ? formatDateOnly(update.deadlineDay, locale)
              : muted(t("notEnforced"))}
          </dd>
          <dt className="text-muted-foreground">{t("collectedAt")}</dt>
          <dd>
            {update.collectedAt ? formatDateTime(update.collectedAt) : muted(t("notReportedValue"))}
          </dd>
        </dl>
      ) : (
        <p className="text-muted-foreground text-sm">{t("notReported")}</p>
      )}
    </section>
  );
}
