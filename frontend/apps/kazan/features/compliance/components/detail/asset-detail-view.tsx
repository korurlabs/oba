"use client";

import { Badge } from "@oba/ui/sky/badge";
import { useState } from "react";
import { useTranslations } from "next-intl";
import { ExternalLink, Pencil, Unlink } from "lucide-react";
import { useDateFormat } from "@oba/shared/i18n/use-date-format";
import { formatMemberPositions } from "@oba/shared/features/organizations/lib/member-positions";
import { useGetMe } from "@oba/shared/features/users/hooks/use-get-me";
import { Link } from "@oba/shared/libs/i18n/navigation";
import { Button } from "@/components/ui/button";
import { isOrganizationAdmin } from "@/features/updates/lib/organization-admin";
import { useAssetByKey, useAssetDetail, useAssetParts } from "../../hooks/use-assets";
import { useReviewAssets } from "../../hooks/use-discovery";
import { assetProviderScope, assetProviderUrl } from "../../lib/asset-discovery";
import { canHaveParts, unlinkPartRequest } from "../../lib/asset-review";
import { isItemId } from "../../lib/compliance-detail-params";
import { COMPLIANCE_ROUTES, assetHref, controlHref, riskHref } from "../../lib/compliance-routes";
import { NO_VALUE } from "../../lib/display";
import { otakRelationUrl } from "../../lib/otak-links";
import { assetErrorKey } from "../../lib/register-errors";
import { reviewerName } from "../../lib/risk-review";
import { AssetSource, type AssetListResponse } from "../../schemas";
import { AssetDialog } from "../asset-dialog";
import { ControlOutcomeChip } from "../control-outcome-chip";
import { DetailRow } from "../detail-row";
import { DiscoveryWarningChips } from "../discovery-chips";
import { CiaTriple, CriticalityChip, RiskLevelChip } from "../register-chips";
import { RegisterLoadError } from "../register-load-error";
import {
  ComplianceDetailLayout,
  DetailLoadError,
  DetailLoading,
  DetailMarkdown,
  DetailNotFound,
  DetailSection,
  LinkedItemList,
  LinkedItemRow,
  LinkedItemsSkeleton,
  type DetailRegister,
} from "./compliance-detail-layout";
import { ItemKeyLink } from "./item-link";

/** The page of the asset a link points at: a part's whole by key, or by id while it has none. */
function assetRefHref(asset: { id: string; key: string | null }): string {
  return assetHref(asset.key ?? asset.id);
}

/** What the provider says about a find: name, type, place, tags and when it was seen. */
function ProviderRows({ asset }: { asset: AssetListResponse }) {
  const t = useTranslations("compliance.assets");
  const { formatDate } = useDateFormat();
  const url = assetProviderUrl(asset);
  const tags = Object.entries(asset.tags ?? {});
  return (
    <>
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
              <Badge variant="outline" key={name} className="font-mono">
                {value ? `${name}=${value}` : name}
              </Badge>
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
          <DiscoveryWarningChips asset={asset} withParts={false} />
        </span>
      </DetailRow>
      {asset.partOf && (
        <DetailRow label={t("columns.partOf")}>
          <Link
            href={assetRefHref(asset.partOf)}
            className="text-primary underline-offset-2 hover:underline"
          >
            {[asset.partOf.key, asset.partOf.name].filter(Boolean).join(" · ")}
          </Link>
        </DetailRow>
      )}
    </>
  );
}

/**
 * The finds linked to the asset as its parts, each a link to its own page,
 * with "Unlink" for admins, which sets the part back to new for another
 * review.
 */
function AssetParts({ asset, canManage }: { asset: AssetListResponse; canManage: boolean }) {
  const t = useTranslations("compliance.assets");
  const query = useAssetParts(asset.id);
  const review = useReviewAssets();
  const parts = query.data?.data ?? [];
  const total = query.data?.pagination?.totalElements ?? parts.length;

  return (
    <DetailSection title={t("detail.parts")}>
      {asset.missingPartCount > 0 && (
        <Badge variant="error" className="self-start">
          {t("discovery.missingParts", { count: asset.missingPartCount })}
        </Badge>
      )}
      {query.isPending ? (
        <LinkedItemsSkeleton />
      ) : query.isError ? (
        <RegisterLoadError isRetrying={query.isFetching} onRetry={() => void query.refetch()} />
      ) : parts.length === 0 ? (
        <p className="text-muted-foreground text-sm">{t("detail.noParts")}</p>
      ) : (
        <>
          <LinkedItemList>
            {parts.map((part) => (
              <li key={part.id} className="flex items-center gap-3 py-2">
                <span className="flex min-w-0 flex-1 flex-col gap-0.5">
                  <Link
                    href={assetRefHref(part)}
                    className="text-foreground truncate text-sm underline-offset-2 hover:underline"
                  >
                    {part.resourceName ?? part.name}
                  </Link>
                  <span className="text-muted-foreground text-xs">
                    {part.resourceType ? t(`resourceTypes.${part.resourceType}`) : NO_VALUE}
                  </span>
                  <DiscoveryWarningChips asset={part} />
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
          </LinkedItemList>
          {total > parts.length && (
            <p className="text-muted-foreground text-xs">
              {t("detail.moreParts", { shown: parts.length, total })}
            </p>
          )}
        </>
      )}
    </DetailSection>
  );
}

/**
 * Reads the asset a page names: by the exact key filter of the asset list,
 * or by id for a find that has no key yet.
 */
function useAssetOfPage(assetRef: string) {
  const byId = isItemId(assetRef);
  const detailQuery = useAssetDetail(byId ? assetRef : null);
  const keyQuery = useAssetByKey(assetRef, { enabled: !byId });
  if (byId) {
    return {
      asset: detailQuery.data?.data,
      isPending: detailQuery.isPending,
      isNotFound: detailQuery.isError && assetErrorKey(detailQuery.error) === "notFound",
      isError: detailQuery.isError,
      isFetching: detailQuery.isFetching,
      refetch: () => void detailQuery.refetch(),
    };
  }
  return {
    asset: keyQuery.data?.data?.[0],
    isPending: keyQuery.isPending,
    isNotFound: false,
    isError: keyQuery.isError,
    isFetching: keyQuery.isFetching,
    refetch: () => void keyQuery.refetch(),
  };
}

/**
 * An asset's page: its owner, levels and status in the properties column,
 * with what its provider says for a find; its description and retirement
 * reason as Markdown; its parts for an inventory asset, and the risks on it
 * and the controls that protect it, each a link to its page. Organization
 * admins edit it and unlink parts.
 */
export function AssetDetailView({ assetRef }: { assetRef: string }) {
  const t = useTranslations("compliance.assets");
  const tRisks = useTranslations("compliance.risks");
  const tPositions = useTranslations("memberPositions");
  const { data: meResponse } = useGetMe();
  const me = meResponse?.data;
  const canManage = isOrganizationAdmin(me, me?.defaultOrganizationId);
  const [isEditOpen, setIsEditOpen] = useState(false);

  const { asset, isPending, isNotFound, isError, isFetching, refetch } = useAssetOfPage(assetRef);
  const register: DetailRegister = { href: COMPLIANCE_ROUTES.assets, label: t("title") };

  if (isNotFound) return <DetailNotFound register={register} />;
  if (isError)
    return <DetailLoadError register={register} isRetrying={isFetching} onRetry={refetch} />;
  if (isPending) return <DetailLoading register={register} />;
  if (!asset) return <DetailNotFound register={register} />;

  const isFind = asset.source !== AssetSource.MANUAL;

  return (
    <ComplianceDetailLayout
      register={register}
      itemKey={asset.key}
      title={asset.name}
      subtitle={t(`categories.${asset.category}`)}
      actions={
        canManage && (
          <Button
            variant="outline"
            size="sm"
            className="gap-1.5"
            onClick={() => setIsEditOpen(true)}
          >
            <Pencil className="size-4" aria-hidden />
            {t("edit")}
          </Button>
        )
      }
      properties={
        <>
          <DetailRow label={t("columns.owner")}>
            {asset.owner ? reviewerName(asset.owner) : NO_VALUE}
          </DetailRow>
          <DetailRow label={t("columns.position")}>
            {formatMemberPositions(asset.ownerPositions, tPositions) || NO_VALUE}
          </DetailRow>
          <DetailRow label={t("columns.supplier")}>
            {asset.supplier ? (
              <a
                href={otakRelationUrl(asset.supplier.id)}
                target="_blank"
                rel="noopener noreferrer"
                className="text-primary underline-offset-2 hover:underline"
              >
                {asset.supplier.name}
              </a>
            ) : (
              NO_VALUE
            )}
          </DetailRow>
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
          <DetailRow label={t("columns.status")}>{t(`statuses.${asset.status}`)}</DetailRow>
          {isFind && <ProviderRows asset={asset} />}
        </>
      }
    >
      <DetailMarkdown title={t("fields.description")} markdown={asset.description} />
      <DetailMarkdown title={t("fields.retirementReason")} markdown={asset.retirementReason} />

      {canHaveParts(asset) && <AssetParts asset={asset} canManage={canManage} />}

      <DetailSection
        title={t("detail.risks")}
        empty={t("detail.noRisks")}
        isEmpty={asset.risks.length === 0}
      >
        <LinkedItemList>
          {asset.risks.map((risk) => (
            <LinkedItemRow
              key={risk.id}
              link={<ItemKeyLink href={riskHref(risk.key)}>{risk.key}</ItemKeyLink>}
              name={risk.title}
              trailing={<RiskLevelChip level={risk.level} />}
            />
          ))}
        </LinkedItemList>
      </DetailSection>

      <DetailSection
        title={tRisks("detail.controls")}
        empty={t("detail.noControls")}
        isEmpty={asset.controls.length === 0}
      >
        <LinkedItemList>
          {asset.controls.map((control) => (
            <LinkedItemRow
              key={control.id}
              link={<ItemKeyLink href={controlHref(control.key)}>{control.key}</ItemKeyLink>}
              name={control.name}
              trailing={<ControlOutcomeChip outcome={control.outcome} />}
            />
          ))}
        </LinkedItemList>
      </DetailSection>

      {canManage && <AssetDialog asset={asset} open={isEditOpen} onOpenChange={setIsEditOpen} />}
    </ComplianceDetailLayout>
  );
}
