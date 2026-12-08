"use client";

import { useState, type ReactNode } from "react";
import { useLocale, useTranslations } from "next-intl";
import { Pencil } from "lucide-react";
import {
  Sheet,
  SheetContent,
  SheetDescription,
  SheetHeader,
  SheetTitle,
} from "@oba/ui/components/sheet";
import { formatDateOnly } from "@oba/shared/lib/date-only";
import { Link } from "@oba/shared/libs/i18n/navigation";
import { Button } from "@/components/ui/button";
import { cn } from "@/lib/utils";
import { SEVERITY_CHIP_CLASSES } from "@/features/vulnerabilities/lib/vulnerability-severity";
import type {
  VulnerabilitySeverity,
  VulnerabilityStatus,
} from "@/features/vulnerabilities/schemas";
import { assetDetailHref, controlKeyHref, vulnerabilityKeyHref } from "../lib/compliance-routes";
import type { RiskListResponse } from "../schemas";
import { DetailRow } from "./detail-row";
import { ControlOutcomeChip } from "./control-outcome-chip";
import { CriticalityChip, RiskLevelChip } from "./register-chips";

/** A linked vulnerability's severity chip and status, in the vulnerability page's words. */
function VulnerabilityStateChips({
  severity,
  status,
}: {
  severity: VulnerabilitySeverity;
  status: VulnerabilityStatus;
}) {
  const t = useTranslations("vulnerabilities");
  return (
    <span className="flex items-center gap-2">
      <span className={cn("kazan-grid-chip", SEVERITY_CHIP_CLASSES[severity])}>
        {t(`severities.${severity}`)}
      </span>
      <span className="text-muted-foreground text-xs">{t(`statuses.${status}`)}</span>
    </span>
  );
}

/** A headed section of the panel with an empty line when it has nothing to show. */
function DetailSection({
  title,
  empty,
  isEmpty,
  children,
}: {
  title: string;
  empty: string;
  isEmpty: boolean;
  children: ReactNode;
}) {
  return (
    <section className="flex flex-col gap-2">
      <h3 className="kazan-grid-heading">{title}</h3>
      {isEmpty ? <p className="text-muted-foreground text-sm">{empty}</p> : children}
    </section>
  );
}

interface RiskDetailSheetProps {
  risk: RiskListResponse | undefined;
  open: boolean;
  canManage: boolean;
  onOpenChange: (open: boolean) => void;
  onEdit: (risk: RiskListResponse) => void;
}

/**
 * The risk's assessment and links in a panel beside the register: its
 * assets, the organization's controls chosen to treat it (each a link to the
 * control list), the Annex A requirements those controls meet (derived,
 * read-only) and the vulnerabilities that make it more likely.
 */
export function RiskDetailSheet({
  risk: current,
  open,
  canManage,
  onOpenChange,
  onEdit,
}: RiskDetailSheetProps) {
  const t = useTranslations("compliance.risks");
  const locale = useLocale();
  // The panel keeps showing the last risk while it slides closed.
  const [risk, setRisk] = useState(current);
  if (current && current !== risk) setRisk(current);

  return (
    <Sheet open={open} onOpenChange={onOpenChange}>
      <SheetContent className="w-full overflow-y-auto sm:max-w-xl">
        {risk && (
          <>
            <SheetHeader>
              <SheetTitle className="flex items-center gap-2">
                <span className="font-mono text-sm">{risk.key}</span>
                <span className="min-w-0">{risk.title}</span>
              </SheetTitle>
              <SheetDescription>{risk.category ?? t("noCategory")}</SheetDescription>
            </SheetHeader>
            <div className="flex flex-col gap-6 px-4 pb-6">
              {canManage && (
                <Button
                  variant="outline"
                  size="sm"
                  className="gap-1.5 self-start"
                  onClick={() => onEdit(risk)}
                >
                  <Pencil className="size-4" aria-hidden />
                  {t("edit")}
                </Button>
              )}
              <dl className="flex flex-col gap-2">
                <DetailRow label={t("fields.score")}>
                  <span className="flex items-center gap-2">
                    <span className="font-mono tabular-nums">
                      {t("scoreFormula", {
                        likelihood: risk.likelihood,
                        impact: risk.impact,
                        score: risk.score,
                      })}
                    </span>
                    <RiskLevelChip level={risk.level} />
                  </span>
                </DetailRow>
                <DetailRow label={t("columns.owner")}>{risk.ownerRole}</DetailRow>
                <DetailRow label={t("columns.treatment")}>
                  {t(`treatments.${risk.treatment}`)}
                </DetailRow>
                <DetailRow label={t("fields.residualLevel")}>
                  {risk.residualLevel ? (
                    <RiskLevelChip level={risk.residualLevel} />
                  ) : (
                    t("residualNotAssessed")
                  )}
                </DetailRow>
                <DetailRow label={t("columns.status")}>{t(`statuses.${risk.status}`)}</DetailRow>
                <DetailRow label={t("fields.approval")}>
                  {risk.approvedOn && risk.approvedBy
                    ? t("approvedOnBy", {
                        date: formatDateOnly(risk.approvedOn, locale),
                        by: risk.approvedBy,
                      })
                    : t(`approvals.${risk.approval}`)}
                </DetailRow>
              </dl>
              {risk.acceptanceJustification && (
                <DetailSection title={t("fields.acceptanceJustification")} empty="" isEmpty={false}>
                  <p className="text-sm whitespace-pre-line">{risk.acceptanceJustification}</p>
                </DetailSection>
              )}
              {risk.description && (
                <p className="text-foreground text-sm whitespace-pre-line">{risk.description}</p>
              )}
              {risk.treatmentPlan && (
                <DetailSection title={t("fields.treatmentPlan")} empty="" isEmpty={false}>
                  <p className="text-sm whitespace-pre-line">{risk.treatmentPlan}</p>
                </DetailSection>
              )}

              <DetailSection
                title={t("detail.assets")}
                empty={t("detail.noAssets")}
                isEmpty={risk.assets.length === 0}
              >
                <ul className="divide-border flex flex-col divide-y">
                  {risk.assets.map((asset) => (
                    <li key={asset.id} className="flex items-center gap-3 py-2">
                      <Link
                        href={assetDetailHref(asset.id)}
                        className="text-primary font-mono text-xs font-semibold underline-offset-2 hover:underline"
                      >
                        {asset.key}
                      </Link>
                      <span className="min-w-0 flex-1 truncate text-sm">{asset.name}</span>
                      <CriticalityChip criticality={asset.criticality} />
                    </li>
                  ))}
                </ul>
              </DetailSection>

              <DetailSection
                title={t("detail.controls")}
                empty={t("detail.noControls")}
                isEmpty={risk.controls.length === 0}
              >
                <ul className="divide-border flex flex-col divide-y">
                  {risk.controls.map((control) => (
                    <li key={control.id} className="flex items-center gap-3 py-2">
                      <Link
                        href={controlKeyHref(control.key)}
                        className="text-primary font-mono text-xs font-semibold underline-offset-2 hover:underline"
                      >
                        {control.key}
                      </Link>
                      <span className="min-w-0 flex-1 truncate text-sm">{control.name}</span>
                      <ControlOutcomeChip outcome={control.outcome} />
                    </li>
                  ))}
                </ul>
              </DetailSection>

              <DetailSection
                title={t("detail.requirements")}
                empty={t("detail.noRequirements")}
                isEmpty={risk.requirements.length === 0}
              >
                <p className="text-muted-foreground text-xs">{t("detail.requirementsHint")}</p>
                <ul className="flex flex-col gap-1">
                  {risk.requirements.map((requirement) => (
                    <li key={requirement.id} className="flex gap-2 text-sm">
                      <span className="font-mono text-xs font-semibold">{requirement.code}</span>
                      <span lang="en" className="min-w-0">
                        {requirement.title}
                      </span>
                    </li>
                  ))}
                </ul>
              </DetailSection>

              <DetailSection
                title={t("detail.vulnerabilities")}
                empty={t("detail.noVulnerabilities")}
                isEmpty={risk.vulnerabilities.length === 0}
              >
                <ul className="divide-border flex flex-col divide-y">
                  {risk.vulnerabilities.map((vulnerability) => (
                    <li key={vulnerability.id} className="flex items-center gap-3 py-2">
                      <Link
                        href={vulnerabilityKeyHref(vulnerability.key)}
                        className="text-primary font-mono text-xs font-semibold underline-offset-2 hover:underline"
                      >
                        {vulnerability.key}
                      </Link>
                      <span className="min-w-0 flex-1 truncate text-sm">{vulnerability.title}</span>
                      <VulnerabilityStateChips
                        severity={vulnerability.severity}
                        status={vulnerability.status}
                      />
                    </li>
                  ))}
                </ul>
              </DetailSection>
            </div>
          </>
        )}
      </SheetContent>
    </Sheet>
  );
}
