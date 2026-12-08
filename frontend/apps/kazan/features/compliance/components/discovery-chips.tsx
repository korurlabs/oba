"use client";

import { useTranslations } from "next-intl";
import { useDateFormat } from "@oba/shared/i18n/use-date-format";
import {
  isAssetMissing,
  isRetiredButSeen,
  type LastSucceededBySource,
} from "../lib/asset-discovery";
import type { AssetListResponse } from "../schemas";

type WatchedAsset = Pick<AssetListResponse, "source" | "status" | "lastSeenAt">;

/**
 * The warnings a reviewer acts on: a find its source no longer returns, and
 * a retired asset whose resource still exists. Nothing while neither holds.
 */
export function DiscoveryWarningChips({
  asset,
  lastSucceeded,
}: {
  asset: WatchedAsset;
  lastSucceeded: LastSucceededBySource;
}) {
  const t = useTranslations("compliance.assets.discovery");
  const { formatDate } = useDateFormat();
  const missing = isAssetMissing(asset, lastSucceeded);
  const retiredButSeen = isRetiredButSeen(asset, lastSucceeded);
  if (!missing && !retiredButSeen) return null;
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
    </>
  );
}
