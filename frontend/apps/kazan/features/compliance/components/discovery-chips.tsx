"use client";

import { useTranslations } from "next-intl";
import { useDateFormat } from "@oba/shared/i18n/use-date-format";
import { isRetiredButSeen } from "../lib/asset-discovery";
import type { AssetListResponse } from "../schemas";

type WatchedAsset = Pick<
  AssetListResponse,
  "source" | "status" | "lastSeenAt" | "missing" | "missingPartCount"
>;

/**
 * The warnings a reviewer acts on: a find its source no longer returns, a
 * retired asset whose resource still exists, and an asset with parts their
 * source no longer returns. Nothing while none holds. Whether a find is
 * missing comes from the server, which compares it with the last complete
 * read of its source. `withParts` false leaves the parts out, where the
 * parts are shown with their own count.
 */
export function DiscoveryWarningChips({
  asset,
  withParts = true,
}: {
  asset: WatchedAsset;
  withParts?: boolean;
}) {
  const t = useTranslations("compliance.assets.discovery");
  const { formatDate } = useDateFormat();
  const missing = asset.missing && asset.lastSeenAt !== null;
  const retiredButSeen = isRetiredButSeen(asset);
  const missingParts = withParts ? asset.missingPartCount : 0;
  if (!missing && !retiredButSeen && missingParts === 0) return null;
  return (
    <>
      {missing && asset.lastSeenAt && (
        <span className="kazan-grid-chip text-destructive border-destructive/40 self-start">
          {t("notSeenSince", { date: formatDate(asset.lastSeenAt) })}
        </span>
      )}
      {retiredButSeen && (
        <span className="kazan-grid-chip self-start border-dashed">{t("retiredButSeen")}</span>
      )}
      {missingParts > 0 && (
        <span className="kazan-grid-chip text-destructive border-destructive/40 self-start">
          {t("missingParts", { count: missingParts })}
        </span>
      )}
    </>
  );
}
