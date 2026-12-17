"use client";

import { useState } from "react";
import { useLocale, useTranslations } from "next-intl";
import { BadgeCheck, ClipboardCheck, Pencil } from "lucide-react";
import { formatDateOnly } from "@oba/shared/lib/date-only";
import { formatMemberPositions } from "@oba/shared/features/organizations/lib/member-positions";
import { useGetMe } from "@oba/shared/features/users/hooks/use-get-me";
import { Button } from "@/components/ui/button";
import { cn } from "@/lib/utils";
import { isOrganizationAdmin } from "@/features/updates/lib/organization-admin";
import { SEVERITY_CHIP_CLASSES } from "@/features/vulnerabilities/lib/vulnerability-severity";
import type {
  VulnerabilitySeverity,
  VulnerabilityStatus,
} from "@/features/vulnerabilities/schemas";
import { useRiskByKey, useRiskDetail } from "../../hooks/use-risks";
import { riskRatingText, type RiskRatingScale } from "../../lib/risk-register";
import { reviewerName } from "../../lib/risk-review";
import { RiskApproval, type RiskReview } from "../../schemas";
import {
  COMPLIANCE_ROUTES,
  assetHref,
  controlHref,
  requirementHref,
  vulnerabilityKeyHref,
} from "../../lib/compliance-routes";
import { ControlOutcomeChip } from "../control-outcome-chip";
import { DetailRow } from "../detail-row";
import { CriticalityChip, NextReviewValue, RiskLevelChip } from "../register-chips";
import { RiskApprovalDialog } from "../risk-approval-dialog";
import { RiskDialog } from "../risk-dialog";
import { RiskReviewDialog } from "../risk-review-dialog";
import {
  ComplianceDetailLayout,
  DetailLoadError,
  DetailLoading,
  DetailMarkdown,
  DetailNotFound,
  DetailSection,
  LinkedItemList,
  LinkedItemRow,
  LinkedQuerySection,
  type DetailRegister,
} from "./compliance-detail-layout";
import { ItemKeyLink } from "./item-link";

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

/** A rating with its name and the fixed definition it was rated against. */
function RiskRatingValue({ scale, rating }: { scale: RiskRatingScale; rating: number }) {
  const t = useTranslations("compliance.risks");
  const text = riskRatingText(t, scale, rating);
  if (!text) return <span className="font-mono tabular-nums">{rating}</span>;
  return (
    <span className="flex flex-col">
      <span>{text.label}</span>
      <span className="text-muted-foreground text-xs">{text.definition}</span>
    </span>
  );
}

/** One review of the history: when, what it decided, who took part, its note and next date. */
function ReviewItem({ review }: { review: RiskReview }) {
  const t = useTranslations("compliance.risks.review");
  const locale = useLocale();
  return (
    <li className="flex flex-col gap-1 py-3">
      <span className="flex flex-wrap items-center gap-2 text-sm">
        <span className="font-medium">{formatDateOnly(review.reviewedOn, locale)}</span>
        <span className="kazan-grid-chip">{t(`outcomes.${review.outcome}`)}</span>
        <span className="text-muted-foreground text-xs">
          {t("history.nextReview", { date: formatDateOnly(review.nextReviewOn, locale) })}
        </span>
      </span>
      <span className="text-muted-foreground text-xs">
        {t("history.reviewers", {
          names: review.reviewers.map((reviewer) => reviewerName(reviewer)).join(", "),
        })}
      </span>
      <p className="text-foreground text-sm whitespace-pre-wrap">{review.note}</p>
    </li>
  );
}

/**
 * A risk's page: its assessment in the properties column, its description,
 * treatment plan and acceptance justification as Markdown, and its links,
 * each to the linked item's page: the assets it is on, the controls chosen
 * to treat it, the requirements those controls meet (derived, read-only) and
 * the vulnerabilities that make it more likely, and its review history,
 * which only the risk read by id carries. The risk is found by its key;
 * organization admins edit and review it, and only its owner approves it.
 */
export function RiskDetailView({ riskKey }: { riskKey: string }) {
  const t = useTranslations("compliance.risks");
  const tPositions = useTranslations("memberPositions");
  const locale = useLocale();
  const { data: meResponse } = useGetMe();
  const me = meResponse?.data;
  const canManage = isOrganizationAdmin(me, me?.defaultOrganizationId);
  const [isEditOpen, setIsEditOpen] = useState(false);
  const [isReviewOpen, setIsReviewOpen] = useState(false);
  const [isApproveOpen, setIsApproveOpen] = useState(false);

  const query = useRiskByKey(riskKey);
  const risk = query.data?.data?.[0];
  const detailQuery = useRiskDetail(risk?.id);
  // The section reads the reviews as a list query of their own: placeholders
  // while the detail loads, the error with a retry when it fails.
  const reviewsQuery = {
    data: { data: detailQuery.data?.data?.reviews },
    isPending: detailQuery.isPending,
    isError: detailQuery.isError,
    isFetching: detailQuery.isFetching,
    refetch: detailQuery.refetch,
  };
  const register: DetailRegister = { href: COMPLIANCE_ROUTES.risks, label: t("title") };

  if (query.isError) {
    return (
      <DetailLoadError
        register={register}
        isRetrying={query.isFetching}
        onRetry={() => void query.refetch()}
      />
    );
  }
  if (query.isPending) return <DetailLoading register={register} />;
  if (!risk) return <DetailNotFound register={register} />;

  // The server lets only the risk's owner approve it; an approved risk needs
  // no approval until a change of its assessment sends it back to review. The
  // dialog stays mounted for the owner, so it closes after the approval it
  // sent has turned the risk APPROVED.
  const isOwner = !!me && me.id === risk.owner.id;
  const canApprove = isOwner && risk.approval !== RiskApproval.APPROVED;

  return (
    <ComplianceDetailLayout
      register={register}
      itemKey={risk.key}
      title={risk.title}
      subtitle={risk.category ?? t("noCategory")}
      actions={
        (canManage || canApprove) && (
          <span className="flex gap-2">
            {canApprove && (
              <Button size="sm" className="gap-1.5" onClick={() => setIsApproveOpen(true)}>
                <BadgeCheck className="size-4" aria-hidden />
                {t("approve.open")}
              </Button>
            )}
            {canManage && (
              <>
                <Button
                  variant="outline"
                  size="sm"
                  className="gap-1.5"
                  onClick={() => setIsReviewOpen(true)}
                >
                  <ClipboardCheck className="size-4" aria-hidden />
                  {t("review.open")}
                </Button>
                <Button
                  variant="outline"
                  size="sm"
                  className="gap-1.5"
                  onClick={() => setIsEditOpen(true)}
                >
                  <Pencil className="size-4" aria-hidden />
                  {t("edit")}
                </Button>
              </>
            )}
          </span>
        )
      }
      properties={
        <>
          <DetailRow label={t("fields.score")}>
            <span className="flex flex-wrap items-center gap-2">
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
          <DetailRow label={t("columns.likelihood")}>
            <RiskRatingValue scale="likelihood" rating={risk.likelihood} />
          </DetailRow>
          <DetailRow label={t("columns.impact")}>
            <RiskRatingValue scale="impact" rating={risk.impact} />
          </DetailRow>
          <DetailRow label={t("columns.owner")}>{reviewerName(risk.owner)}</DetailRow>
          <DetailRow label={t("columns.position")}>
            {formatMemberPositions(risk.ownerPositions, tPositions)}
          </DetailRow>
          <DetailRow label={t("columns.treatment")}>{t(`treatments.${risk.treatment}`)}</DetailRow>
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
              ? t(risk.approval === RiskApproval.IN_REVIEW ? "inReviewSince" : "approvedOnBy", {
                  date: formatDateOnly(risk.approvedOn, locale),
                  by: reviewerName(risk.approvedBy),
                })
              : t(`approvals.${risk.approval}`)}
          </DetailRow>
          <DetailRow label={t("columns.lastReview")}>
            {risk.lastReviewedOn ? formatDateOnly(risk.lastReviewedOn, locale) : t("review.never")}
          </DetailRow>
          <DetailRow label={t("columns.nextReview")}>
            <NextReviewValue
              overdue={risk.reviewOverdue}
              formatted={risk.nextReviewOn ? formatDateOnly(risk.nextReviewOn, locale) : null}
            />
          </DetailRow>
        </>
      }
    >
      <DetailMarkdown title={t("fields.description")} markdown={risk.description} />
      <DetailMarkdown title={t("fields.treatmentPlan")} markdown={risk.treatmentPlan} />
      <DetailMarkdown
        title={t("fields.acceptanceJustification")}
        markdown={risk.acceptanceJustification}
      />

      <DetailSection
        title={t("detail.assets")}
        empty={t("detail.noAssets")}
        isEmpty={risk.assets.length === 0}
      >
        <LinkedItemList>
          {risk.assets.map((asset) => (
            <LinkedItemRow
              key={asset.id}
              link={<ItemKeyLink href={assetHref(asset.key)}>{asset.key}</ItemKeyLink>}
              name={asset.name}
              trailing={<CriticalityChip criticality={asset.criticality} />}
            />
          ))}
        </LinkedItemList>
      </DetailSection>

      <DetailSection
        title={t("detail.controls")}
        empty={t("detail.noControls")}
        isEmpty={risk.controls.length === 0}
      >
        <LinkedItemList>
          {risk.controls.map((control) => (
            <LinkedItemRow
              key={control.id}
              link={<ItemKeyLink href={controlHref(control.key)}>{control.key}</ItemKeyLink>}
              name={control.name}
              trailing={<ControlOutcomeChip outcome={control.outcome} />}
            />
          ))}
        </LinkedItemList>
      </DetailSection>

      <DetailSection
        title={t("detail.requirements")}
        hint={risk.requirements.length > 0 ? t("detail.requirementsHint") : undefined}
        empty={t("detail.noRequirements")}
        isEmpty={risk.requirements.length === 0}
      >
        <LinkedItemList>
          {risk.requirements.map((requirement) => (
            <LinkedItemRow
              key={requirement.id}
              link={
                <ItemKeyLink href={requirementHref(requirement.code)}>
                  {requirement.code}
                </ItemKeyLink>
              }
              name={requirement.title}
              lang="en"
            />
          ))}
        </LinkedItemList>
      </DetailSection>

      <DetailSection
        title={t("detail.vulnerabilities")}
        empty={t("detail.noVulnerabilities")}
        isEmpty={risk.vulnerabilities.length === 0}
      >
        <LinkedItemList>
          {risk.vulnerabilities.map((vulnerability) => (
            <LinkedItemRow
              key={vulnerability.id}
              link={
                <ItemKeyLink href={vulnerabilityKeyHref(vulnerability.key)}>
                  {vulnerability.key}
                </ItemKeyLink>
              }
              name={vulnerability.title}
              trailing={
                <VulnerabilityStateChips
                  severity={vulnerability.severity}
                  status={vulnerability.status}
                />
              }
            />
          ))}
        </LinkedItemList>
      </DetailSection>

      <LinkedQuerySection<RiskReview>
        title={t("review.history.title")}
        empty={t("review.history.empty")}
        query={reviewsQuery}
        renderItem={(review) => <ReviewItem key={review.id} review={review} />}
      />

      {canManage && (
        <>
          <RiskDialog risk={risk} open={isEditOpen} onOpenChange={setIsEditOpen} />
          <RiskReviewDialog risk={risk} open={isReviewOpen} onOpenChange={setIsReviewOpen} />
        </>
      )}
      {isOwner && (
        <RiskApprovalDialog risk={risk} open={isApproveOpen} onOpenChange={setIsApproveOpen} />
      )}
    </ComplianceDetailLayout>
  );
}
