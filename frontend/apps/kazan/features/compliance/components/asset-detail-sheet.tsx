"use client";

import type { ReactNode } from "react";
import { useTranslations } from "next-intl";
import { Pencil } from "lucide-react";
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
import { NO_VALUE } from "../lib/display";
import { useRisksOfAsset } from "../hooks/use-risks";
import { COMPLIANCE_ROUTES } from "../lib/compliance-routes";
import type { Asset } from "../schemas";
import { CiaTriple, CriticalityChip, RiskLevelChip } from "./register-chips";
import { RegisterLoadError } from "./register-load-error";

/** A label and its value in a detail panel. */
export function DetailRow({ label, children }: { label: string; children: ReactNode }) {
  return (
    <div className="grid grid-cols-[8rem_minmax(0,1fr)] items-start gap-3 text-sm">
      <dt className="text-muted-foreground">{label}</dt>
      <dd className="text-foreground min-w-0 break-words">{children}</dd>
    </div>
  );
}

/** The risk list narrowed to one risk, opened in its detail panel. */
export function riskDetailHref(riskId: string): string {
  return `${COMPLIANCE_ROUTES.risks}?selected=${encodeURIComponent(riskId)}`;
}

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
    return (
      <RegisterLoadError
        error={query.error}
        isRetrying={query.isFetching}
        onRetry={() => void query.refetch()}
      />
    );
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

interface AssetDetailSheetProps {
  asset: Asset | undefined;
  open: boolean;
  canManage: boolean;
  onOpenChange: (open: boolean) => void;
  onEdit: (asset: Asset) => void;
}

/** The asset's fields and the risks on it, in a panel beside the list. */
export function AssetDetailSheet({
  asset,
  open,
  canManage,
  onOpenChange,
  onEdit,
}: AssetDetailSheetProps) {
  const t = useTranslations("compliance.assets");

  return (
    <Sheet open={open} onOpenChange={onOpenChange}>
      <SheetContent className="w-full overflow-y-auto sm:max-w-lg">
        {asset && (
          <>
            <SheetHeader>
              <SheetTitle className="flex items-center gap-2">
                <span className="font-mono text-sm">{asset.key}</span>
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
                <DetailRow label={t("columns.owner")}>{asset.ownerRole}</DetailRow>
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
