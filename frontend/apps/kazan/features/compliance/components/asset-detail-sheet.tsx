"use client";

import { useState } from "react";
import { useTranslations } from "next-intl";
import { ExternalLink, Pencil, Unlink } from "lucide-react";
import {
  Sheet,
  SheetContent,
  SheetDescription,
  SheetHeader,
  SheetTitle,
} from "@oba/ui/components/sheet";
import { Link } from "@oba/shared/libs/i18n/navigation";
import { Button } from "@/components/ui/button";
import { Skeleton } from "@/components/ui/skeleton";
import { useDateFormat } from "@oba/shared/i18n/use-date-format";
import { NO_VALUE } from "../lib/display";
import { useAssetParts } from "../hooks/use-assets";
import { useReviewAssets } from "../hooks/use-discovery";
import { useRisksOfAsset } from "../hooks/use-risks";
import {
  assetProviderScope,
  assetProviderUrl,
  type LastSucceededBySource,
} from "../lib/asset-discovery";
import { canHaveParts, unlinkPartRequest } from "../lib/asset-review";
import { assetDetailHref, riskDetailHref } from "../lib/compliance-routes";
import { AssetSource, type AssetListResponse } from "../schemas";
import { DetailRow } from "./detail-row";
import { DiscoveryWarningChips } from "./discovery-chips";
import { CiaTriple, CriticalityChip, RiskLevelChip } from "./register-chips";
import { RegisterLoadError } from "./register-load-error";

/** The risks on the asset, from the risk list filtered by the asset. */
function AssetRisks({ assetId }: { assetId: string }) {
  const t = useTranslations("compliance.assets");
  const query = useRisksOfAsset(assetId);
  const risks = query.data?.data ?? [];

  if (query.isPending) {
    return (
      <div className="flex flex-col gap-2" aria-busy="true">
        <Skeleton className="h-8 w-full" />
        <Skeleton className="h-8 w-full" />
      </div>
    );
  }
  if (query.isError) {
    return <RegisterLoadError isRetrying={query.isFetching} onRetry={() => void query.refetch()} />;
  }
  if (risks.length === 0) {
    return <p className="text-muted-foreground text-sm">{t("detail.noRisks")}</p>;
  }
  return (
    <ul className="divide-border flex flex-col divide-y">
      {risks.map((risk) => (
        <li key={risk.id} className="flex items-center gap-3 py-2">
          <Link
            href={riskDetailHref(risk.id)}
            className="text-primary font-mono text-xs font-semibold underline-offset-2 hover:underline"
          >
            {risk.key}
          </Link>
          <span className="text-foreground min-w-0 flex-1 truncate text-sm">{risk.title}</span>
          <RiskLevelChip level={risk.level} />
        </li>
      ))}
    </ul>
  );
}

/** What the provider says about a find: name, type, place, tags and when it was seen. */
function ProviderData({
  asset,
  lastSucceeded,
}: {
  asset: AssetListResponse;
  lastSucceeded: LastSucceededBySource;
}) {
  const t = useTranslations("compliance.assets");
  const { formatDate } = useDateFormat();
  const url = assetProviderUrl(asset);
  const tags = Object.entries(asset.tags ?? {});
  return (
    <dl className="flex flex-col gap-2">
      <DetailRow label={t("columns.source")}>{t(`sources.${asset.source}`)}</DetailRow>
      {asset.discoveryStatus && (
        <DetailRow label={t("columns.discoveryStatus")}>
          {t(`discoveryStatuses.${asset.discoveryStatus}`)}
          {asset.reviewNote && (
            <span className="text-muted-foreground block text-xs whitespace-pre-line">
              {asset.reviewNote}
            </span>
          )}
        </DetailRow>
      )}
      <DetailRow label={t("columns.resourceType")}>
        {asset.resourceType ? t(`resourceTypes.${asset.resourceType}`) : NO_VALUE}
      </DetailRow>
      <DetailRow label={t("columns.resourceName")}>{asset.resourceName ?? NO_VALUE}</DetailRow>
      <DetailRow label={t("detail.externalId")}>
        <span className="font-mono text-xs break-all">{asset.externalId ?? NO_VALUE}</span>
        {url && (
          <a
            href={url}
            target="_blank"
            rel="noopener noreferrer"
            className="text-primary mt-1 flex items-center gap-1 text-xs underline-offset-2 hover:underline"
          >
            <ExternalLink className="size-3.5" aria-hidden />
            {t(`detail.openIn.${asset.source}`)}
          </a>
        )}
      </DetailRow>
      <DetailRow label={t("columns.providerScope")}>
        <span className="break-all">{assetProviderScope(asset) ?? NO_VALUE}</span>
      </DetailRow>
      <DetailRow label={t("columns.region")}>{asset.region ?? NO_VALUE}</DetailRow>
      {asset.detail && <DetailRow label={t("detail.providerDetail")}>{asset.detail}</DetailRow>}
      <DetailRow label={t("detail.tags")}>
        {tags.length === 0 ? (
          NO_VALUE
        ) : (
          <span className="flex flex-wrap gap-1">
            {tags.map(([name, value]) => (
              <span key={name} className="kazan-grid-chip font-mono text-xs">
                {value ? `${name}=${value}` : name}
              </span>
            ))}
          </span>
        )}
      </DetailRow>
      <DetailRow label={t("columns.firstSeen")}>
        {asset.firstSeenAt ? formatDate(asset.firstSeenAt) : NO_VALUE}
      </DetailRow>
      <DetailRow label={t("columns.lastSeen")}>
        <span className="flex flex-col gap-1">
          <span>{asset.lastSeenAt ? formatDate(asset.lastSeenAt) : NO_VALUE}</span>
          <DiscoveryWarningChips asset={asset} lastSucceeded={lastSucceeded} />
        </span>
      </DetailRow>
      {asset.partOfAssetId && (
        <DetailRow label={t("columns.partOf")}>
          <Link
            href={assetDetailHref(asset.partOfAssetId)}
            className="text-primary underline-offset-2 hover:underline"
          >
            {[asset.partOfAssetKey, asset.partOfAssetName].filter(Boolean).join(" · ")}
          </Link>
        </DetailRow>
      )}
    </dl>
  );
}

/**
 * The finds linked to the asset, each with "Unlink" for admins, which sets
 * the part back to new for another review.
 */
function AssetParts({
  assetId,
  canManage,
  lastSucceeded,
}: {
  assetId: string;
  canManage: boolean;
  lastSucceeded: LastSucceededBySource;
}) {
  const t = useTranslations("compliance.assets");
  const query = useAssetParts(assetId);
  const review = useReviewAssets();
  const parts = query.data?.data ?? [];
  const total = query.data?.pagination?.totalElements ?? parts.length;

  if (query.isPending) {
    return (
      <div className="flex flex-col gap-2" aria-busy="true">
        <Skeleton className="h-8 w-full" />
      </div>
    );
  }
  if (query.isError) {
    return <RegisterLoadError isRetrying={query.isFetching} onRetry={() => void query.refetch()} />;
  }
  if (parts.length === 0) {
    return <p className="text-muted-foreground text-sm">{t("detail.noParts")}</p>;
  }
  return (
    <>
      <ul className="divide-border flex flex-col divide-y">
        {parts.map((part) => (
          <li key={part.id} className="flex items-center gap-3 py-2">
            <span className="flex min-w-0 flex-1 flex-col gap-0.5">
              <Link
                href={assetDetailHref(part.id)}
                className="text-foreground truncate text-sm underline-offset-2 hover:underline"
              >
                {part.resourceName ?? part.name}
              </Link>
              <span className="text-muted-foreground text-xs">
                {part.resourceType ? t(`resourceTypes.${part.resourceType}`) : NO_VALUE}
              </span>
              <DiscoveryWarningChips asset={part} lastSucceeded={lastSucceeded} />
            </span>
            {canManage && (
              <Button
                variant="ghost"
                size="sm"
                className="shrink-0 gap-1.5"
                disabled={review.isPending}
                aria-label={t("detail.unlinkTitle", { name: part.resourceName ?? part.name })}
                onClick={() => review.mutate(unlinkPartRequest(part))}
              >
                <Unlink className="size-4" aria-hidden />
                {t("detail.unlink")}
              </Button>
            )}
          </li>
        ))}
      </ul>
      {total > parts.length && (
        <p className="text-muted-foreground text-xs">
          {t("detail.moreParts", { shown: parts.length, total })}
        </p>
      )}
    </>
  );
}

interface AssetDetailSheetProps {
  asset: AssetListResponse | undefined;
  open: boolean;
  canManage: boolean;
  /** When each source last read everything, to flag what it no longer returns. */
  lastSucceeded: LastSucceededBySource;
  onOpenChange: (open: boolean) => void;
  onEdit: (asset: AssetListResponse) => void;
}

/**
 * The asset's fields and the risks on it, in a panel beside the list; a find
 * adds what its provider says, and an inventory asset lists its parts.
 */
export function AssetDetailSheet({
  asset: current,
  open,
  canManage,
  lastSucceeded,
  onOpenChange,
  onEdit,
}: AssetDetailSheetProps) {
  const t = useTranslations("compliance.assets");
  // The panel keeps showing the last asset while it slides closed.
  const [asset, setAsset] = useState(current);
  if (current && current !== asset) setAsset(current);

  return (
    <Sheet open={open} onOpenChange={onOpenChange}>
      <SheetContent className="w-full overflow-y-auto sm:max-w-lg">
        {asset && (
          <>
            <SheetHeader>
              <SheetTitle className="flex items-center gap-2">
                {asset.key && <span className="font-mono text-sm">{asset.key}</span>}
                <span className="min-w-0">{asset.name}</span>
              </SheetTitle>
              <SheetDescription>{t(`categories.${asset.category}`)}</SheetDescription>
            </SheetHeader>
            <div className="flex flex-col gap-6 px-4 pb-6">
              {canManage && (
                <Button
                  variant="outline"
                  size="sm"
                  className="gap-1.5 self-start"
                  onClick={() => onEdit(asset)}
                >
                  <Pencil className="size-4" aria-hidden />
                  {t("edit")}
                </Button>
              )}
              <dl className="flex flex-col gap-2">
                <DetailRow label={t("columns.owner")}>{asset.ownerRole ?? NO_VALUE}</DetailRow>
                <DetailRow label={t("fields.location")}>{asset.location ?? NO_VALUE}</DetailRow>
                <DetailRow label={t("columns.cia")}>
                  <CiaTriple
                    confidentiality={asset.confidentiality}
                    integrity={asset.integrity}
                    availability={asset.availability}
                  />
                </DetailRow>
                <DetailRow label={t("fields.criticality")}>
                  <CriticalityChip criticality={asset.criticality} />
                </DetailRow>
                <DetailRow label={t("columns.status")}>
                  {t(`statuses.${asset.status}`)}
                  {asset.retirementReason && (
                    <span className="text-muted-foreground block text-xs whitespace-pre-line">
                      {asset.retirementReason}
                    </span>
                  )}
                </DetailRow>
              </dl>
              {asset.description && (
                <p className="text-foreground text-sm whitespace-pre-line">{asset.description}</p>
              )}
              {asset.source !== AssetSource.MANUAL && (
                <section className="flex flex-col gap-2">
                  <h3 className="kazan-grid-heading">{t("detail.provider")}</h3>
                  <ProviderData asset={asset} lastSucceeded={lastSucceeded} />
                </section>
              )}
              {canHaveParts(asset) && (
                <section className="flex flex-col gap-2">
                  <h3 className="kazan-grid-heading">{t("detail.parts")}</h3>
                  <AssetParts
                    assetId={asset.id}
                    canManage={canManage}
                    lastSucceeded={lastSucceeded}
                  />
                </section>
              )}
              <section className="flex flex-col gap-2">
                <h3 className="kazan-grid-heading">{t("detail.risks")}</h3>
                <AssetRisks assetId={asset.id} />
              </section>
            </div>
          </>
        )}
      </SheetContent>
    </Sheet>
  );
}
