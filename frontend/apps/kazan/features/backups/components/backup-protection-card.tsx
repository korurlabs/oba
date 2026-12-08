"use client";

import type { ReactNode } from "react";
import { useTranslations } from "next-intl";
import { Card } from "@/components/ui/card";
import { cn } from "@/lib/utils";
import { isStorageBlobSource, onOffKey, storageBlobProtection } from "../lib/backup-status";
import type { BackupSourceDetailResponse } from "../schemas";

/** The ISO 8601 period the schedule sentences select on when the vault's period is not known. */
const UNKNOWN_PERIOD = "other";

/*
 * On reads green and Off red, because an Off layer is what turns a source
 * Needs attention. Unknown (not checked yet) stays muted, so it never reads
 * as a problem or as safe.
 */
const STATE_CLASS = {
  on: "text-green-700 dark:text-green-400",
  off: "text-red-700 dark:text-red-400",
  unknown: "text-muted-foreground",
} as const;

/**
 * How a source is protected, in plain words. A file storage account has two
 * layers: the vault's off-site copy, which survives the loss of the whole
 * account, and the account's built-in recovery, which undoes mistakes inside
 * it. A PostgreSQL server shows Azure's own point-in-time restore window and
 * whether a copy is kept in a second region. Every setting says On or Off, or
 * that it is not known before Kazan first checked Azure.
 */
export function BackupProtectionCard({ source }: { source: BackupSourceDetailResponse }) {
  const t = useTranslations("backupRuns");
  return (
    <Card className="flex flex-col gap-3 p-5">
      <h2 className="kazan-grid-label flex items-center gap-2">{t("protection.title")}</h2>
      {isStorageBlobSource(source) ? (
        <StorageBlobProtection source={source} />
      ) : (
        <PostgresProtection source={source} />
      )}
    </Card>
  );
}

function StorageBlobProtection({ source }: { source: BackupSourceDetailResponse }) {
  const t = useTranslations("backupRuns.protection.storageBlob");
  const tRoot = useTranslations("backupRuns");
  const layers = storageBlobProtection(source);
  const vault = source.vaultName ?? tRoot("notKnown");

  const vaultCopyWhat =
    source.containerCount === null
      ? t("vaultCopy.descriptionNoCount", { vault })
      : t("vaultCopy.description", { count: source.containerCount, vault });
  const vaultCopyWhen =
    source.scheduleTime !== null && source.retentionDays !== null
      ? t("vaultCopy.schedule", {
          period: source.schedulePeriod ?? UNKNOWN_PERIOD,
          time: source.scheduleTime,
          days: source.retentionDays,
        })
      : t("vaultCopy.scheduleUnknown");

  const pointInTime =
    source.pointInTimeRestoreDays === null
      ? t("pointInTime.descriptionOff")
      : t("pointInTime.description", { days: source.pointInTimeRestoreDays });

  return (
    <>
      <p className="text-muted-foreground text-sm leading-relaxed">{t("intro")}</p>

      <LayerHeading title={t("offsite.title")} description={t("offsite.description")} />
      <ProtectionSetting
        title={t("vaultCopy.title")}
        description={`${vaultCopyWhat} ${vaultCopyWhen}`}
        enabled={layers.vaultCopy}
      />

      <LayerHeading title={t("builtIn.title")} description={t("builtIn.description")} />
      <ProtectionSetting
        title={t("pointInTime.title")}
        description={pointInTime}
        enabled={layers.pointInTimeRestore}
      />
      <ProtectionSetting
        title={t("versioning.title")}
        description={t("versioning.description")}
        enabled={layers.versioning}
      />
      <ProtectionSetting
        title={t("recycleBin.title")}
        description={recycleBinDescription(t, source)}
        enabled={recycleBinEnabled(layers.blobSoftDelete, layers.containerSoftDelete)}
      />
    </>
  );
}

function PostgresProtection({ source }: { source: BackupSourceDetailResponse }) {
  const t = useTranslations("backupRuns.protection.postgres");
  // For a PostgreSQL server the point-in-time window is its backup retention.
  const days = source.retentionDays;
  return (
    <>
      <p className="text-muted-foreground text-sm leading-relaxed">{t("intro")}</p>
      <ProtectionSetting
        title={t("pointInTime.title")}
        description={
          days === null
            ? t("pointInTime.descriptionUnknown")
            : t("pointInTime.description", { days })
        }
        enabled={days === null ? null : true}
      />
      <ProtectionSetting
        title={t("geoRedundancy.title")}
        description={t("geoRedundancy.description")}
        enabled={source.geoRedundant}
      />
    </>
  );
}

type StorageBlobTranslator = ReturnType<
  typeof useTranslations<"backupRuns.protection.storageBlob">
>;

/** Names the days each kind of deletion stays recoverable, and which kind is not kept at all. */
function recycleBinDescription(t: StorageBlobTranslator, source: BackupSourceDetailResponse) {
  const fileDays = source.blobSoftDeleteDays;
  const containerDays = source.containerSoftDeleteDays;
  if (fileDays !== null && containerDays !== null) {
    return t("recycleBin.both", { fileDays, containerDays });
  }
  if (fileDays !== null) return t("recycleBin.filesOnly", { fileDays });
  if (containerDays !== null) return t("recycleBin.containersOnly", { containerDays });
  return t("recycleBin.off");
}

/**
 * The recycle bin is On only when it keeps both deleted files and deleted
 * containers, as the server's health rule reads it; either half off is Off.
 */
function recycleBinEnabled(files: boolean | null, containers: boolean | null): boolean | null {
  if (files === false || containers === false) return false;
  if (files === null || containers === null) return null;
  return true;
}

function LayerHeading({ title, description }: { title: string; description: string }) {
  return (
    <div className="flex flex-col gap-0.5 pt-2">
      <h3 className="text-foreground text-sm font-semibold">{title}</h3>
      <p className="text-muted-foreground text-[13px] leading-relaxed">{description}</p>
    </div>
  );
}

function ProtectionSetting({
  title,
  description,
  enabled,
}: {
  title: string;
  description: ReactNode;
  enabled: boolean | null;
}) {
  const t = useTranslations("backupRuns");
  const state = onOffKey(enabled);
  return (
    <div className="bg-muted/40 flex items-start justify-between gap-4 px-3 py-2.5">
      <div className="flex min-w-0 flex-col gap-0.5">
        <span className="text-foreground text-sm font-medium">{title}</span>
        <span className="text-muted-foreground text-[13px] leading-relaxed">{description}</span>
      </div>
      <span
        className={cn(
          "shrink-0 text-sm font-semibold whitespace-nowrap",
          STATE_CLASS[state ?? "unknown"]
        )}
      >
        {state ? t(state) : t("notKnown")}
      </span>
    </div>
  );
}
