"use client";

import { Badge } from "@oba/ui/sky/badge";
import { useState } from "react";
import { useTranslations } from "next-intl";
import { Pencil } from "lucide-react";
import { useDateFormat } from "@oba/shared/i18n/use-date-format";
import { useGetMe } from "@oba/shared/features/users/hooks/use-get-me";
import { Button } from "@/components/ui/button";
import { cn } from "@/lib/utils";
import { isOrganizationAdmin } from "@/features/updates/lib/organization-admin";
import { useRisksOfRequirement } from "../../hooks/use-risks";
import { useRequirementByCode } from "../../hooks/use-statement-of-applicability";
import { COMPLIANCE_ROUTES, controlHref, riskHref } from "../../lib/compliance-routes";
import { NO_VALUE } from "../../lib/display";
import { applicabilityDeciderName } from "../../lib/requirement-display";
import type { RiskListResponse } from "../../schemas";
import { ApplicabilityDialog } from "../applicability-dialog";
import { ControlOutcomeChip } from "../control-outcome-chip";
import { DetailRow } from "../detail-row";
import { RiskLevelChip } from "../register-chips";
import { RequirementStatusChip } from "../requirement-status-chip";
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

/**
 * An ISO 27001 requirement's page: its theme, applicability and derived
 * status in the properties column; what it asks, how it looks in practice
 * and the reason for its applicability as Markdown; the organization's
 * controls linked to it and the risks those controls treat, each a link to
 * its page. The title is ISO's short English title in every locale.
 * Organization admins set its applicability.
 */
export function RequirementDetailView({ code }: { code: string }) {
  const t = useTranslations("compliance.soa");
  const tDetail = useTranslations("compliance.detail");
  const { formatDate } = useDateFormat();
  const { data: meResponse } = useGetMe();
  const me = meResponse?.data;
  const canManage = isOrganizationAdmin(me, me?.defaultOrganizationId);
  const [isEditOpen, setIsEditOpen] = useState(false);

  const query = useRequirementByCode(code);
  const requirement = query.data?.data?.[0];
  const risksQuery = useRisksOfRequirement(requirement?.id);
  const register: DetailRegister = { href: COMPLIANCE_ROUTES.requirements, label: t("title") };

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
  if (!requirement) return <DetailNotFound register={register} />;

  const decidedBy = applicabilityDeciderName(requirement);

  return (
    <ComplianceDetailLayout
      register={register}
      itemKey={requirement.code}
      title={requirement.title}
      subtitle={requirement.theme ? t(`themes.${requirement.theme}`) : undefined}
      actions={
        canManage && (
          <Button
            variant="outline"
            size="sm"
            className="gap-1.5"
            onClick={() => setIsEditOpen(true)}
          >
            <Pencil className="size-4" aria-hidden />
            {t("editApplicability", { code: requirement.code })}
          </Button>
        )
      }
      properties={
        <>
          <DetailRow label={t("columns.theme")}>
            {requirement.theme ? t(`themes.${requirement.theme}`) : NO_VALUE}
          </DetailRow>
          <DetailRow label={t("columns.applicable")}>
            <Badge
              variant="outline"
              className={cn(!requirement.applicable && "text-muted-foreground border-dashed")}
            >
              {requirement.applicable ? t("applicable.yes") : t("applicable.no")}
            </Badge>
          </DetailRow>
          {decidedBy && (
            <DetailRow label={tDetail("decidedBy")}>
              {decidedBy}
              {requirement.applicabilityUpdatedAt && (
                <span className="text-muted-foreground block text-xs">
                  {formatDate(requirement.applicabilityUpdatedAt)}
                </span>
              )}
            </DetailRow>
          )}
          <DetailRow label={t("columns.status")}>
            <RequirementStatusChip status={requirement.status} />
          </DetailRow>
        </>
      }
    >
      <DetailMarkdown title={t("details.description")} markdown={requirement.description} />
      <DetailMarkdown title={t("details.guidance")} markdown={requirement.guidance} />
      <DetailMarkdown
        title={requirement.applicable ? t("inclusionReason") : t("exclusionReason")}
        markdown={requirement.justification}
      />

      <DetailSection
        title={t("columns.controls")}
        empty={t("noControls")}
        isEmpty={requirement.controls.length === 0}
      >
        <LinkedItemList>
          {requirement.controls.map((control) => (
            <LinkedItemRow
              key={control.id}
              link={<ItemKeyLink href={controlHref(control.key)}>{control.key}</ItemKeyLink>}
              name={control.name}
              trailing={<ControlOutcomeChip outcome={control.outcome} />}
            />
          ))}
        </LinkedItemList>
      </DetailSection>

      <LinkedQuerySection<RiskListResponse>
        title={tDetail("risks")}
        hint={tDetail("requirementRisksHint")}
        empty={tDetail("noRisks")}
        query={risksQuery}
        renderItem={(risk) => (
          <LinkedItemRow
            key={risk.id}
            link={<ItemKeyLink href={riskHref(risk.key)}>{risk.key}</ItemKeyLink>}
            name={risk.title}
            trailing={<RiskLevelChip level={risk.level} />}
          />
        )}
      />

      {canManage && (
        <ApplicabilityDialog
          requirement={requirement}
          open={isEditOpen}
          onOpenChange={setIsEditOpen}
        />
      )}
    </ComplianceDetailLayout>
  );
}
