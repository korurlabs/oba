"use client";

import { useState } from "react";
import { useLocale, useTranslations } from "next-intl";
import { Pencil } from "lucide-react";
import { AttachmentSection, StorageEntityType } from "@oba/shared/features/attachments";
import { formatDateOnly, todayDateOnly } from "@oba/shared/lib/date-only";
import { useDateFormat } from "@oba/shared/i18n/use-date-format";
import { useGetMe } from "@oba/shared/features/users/hooks/use-get-me";
import { Button } from "@oba/ui/sky/button";
import { cn } from "@/lib/utils";
import { isOrganizationAdmin } from "@/features/updates/lib/organization-admin";
import { useEvidenceByKey } from "../../hooks/use-evidence";
import { COMPLIANCE_ROUTES, controlHref } from "../../lib/compliance-routes";
import { NO_VALUE } from "../../lib/display";
import { EvidenceType, isEvidenceEditable } from "../../schemas";
import { ControlOutcomeChip } from "../control-outcome-chip";
import { DetailRow } from "../detail-row";
import { EvidenceDialog } from "../evidence-dialog";
import { EvidenceSource } from "../evidence-source";
import {
  ComplianceDetailLayout,
  DetailLoadError,
  DetailLoading,
  DetailMarkdown,
  DetailNotFound,
  DetailSection,
  LinkedItemList,
  LinkedItemRow,
  type DetailRegister,
} from "./compliance-detail-layout";
import { ItemKeyLink } from "./item-link";

/**
 * An evidence item's page: its type, source, collection date and validity in
 * the properties column, its description as Markdown, its files for a file
 * evidence, and the controls it supports, each a link to the control's page.
 * Organization admins edit it.
 */
export function EvidenceDetailView({ evidenceKey }: { evidenceKey: string }) {
  const t = useTranslations("compliance.evidence");
  const tDetail = useTranslations("compliance.detail");
  const locale = useLocale();
  const { formatDate } = useDateFormat();
  const { data: meResponse } = useGetMe();
  const me = meResponse?.data;
  const canManage = isOrganizationAdmin(me, me?.defaultOrganizationId);
  const [isEditOpen, setIsEditOpen] = useState(false);

  const query = useEvidenceByKey(evidenceKey);
  const evidence = query.data?.data?.[0];
  const register: DetailRegister = { href: COMPLIANCE_ROUTES.evidence, label: t("title") };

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
  if (!evidence) return <DetailNotFound register={register} />;

  const expired = evidence.validUntil !== null && evidence.validUntil < todayDateOnly();
  const collectedBy = [evidence.collectedByFirstName, evidence.collectedByLastName]
    .filter(Boolean)
    .join(" ");

  return (
    <ComplianceDetailLayout
      register={register}
      itemKey={evidence.key}
      title={evidence.title}
      subtitle={t(`types.${evidence.type}`)}
      actions={
        canManage &&
        isEvidenceEditable(evidence.type) && (
          <Button
            variant="outline"
            size="sm"
            className="gap-1.5"
            onClick={() => setIsEditOpen(true)}
          >
            <Pencil className="size-4" aria-hidden />
            {tDetail("edit")}
          </Button>
        )
      }
      properties={
        <>
          <DetailRow label={t("columns.type")}>{t(`types.${evidence.type}`)}</DetailRow>
          <DetailRow label={t("columns.source")}>
            <EvidenceSource evidence={evidence} />
          </DetailRow>
          <DetailRow label={t("columns.collectedAt")}>
            {formatDateOnly(evidence.collectedAt, locale)}
          </DetailRow>
          <DetailRow label={tDetail("collectedBy")}>{collectedBy || NO_VALUE}</DetailRow>
          <DetailRow label={t("columns.validUntil")}>
            {evidence.validUntil ? (
              <span className={cn(expired && "text-destructive font-medium")}>
                {formatDateOnly(evidence.validUntil, locale)}
                {expired && ` (${t("expired")})`}
              </span>
            ) : (
              NO_VALUE
            )}
          </DetailRow>
          <DetailRow label={tDetail("updatedAt")}>{formatDate(evidence.updatedAt)}</DetailRow>
        </>
      }
    >
      <DetailMarkdown title={t("fields.description")} markdown={evidence.description} />

      {evidence.type === EvidenceType.FILE && (
        <AttachmentSection
          entityType={StorageEntityType.EVIDENCE}
          entityId={evidence.id}
          title={t("fields.files")}
          readOnly
        />
      )}

      <DetailSection
        title={t("fields.controls")}
        empty={t("noControls")}
        isEmpty={evidence.controls.length === 0}
      >
        <LinkedItemList>
          {evidence.controls.map((control) => (
            <LinkedItemRow
              key={control.id}
              link={<ItemKeyLink href={controlHref(control.key)}>{control.key}</ItemKeyLink>}
              name={control.name}
              trailing={<ControlOutcomeChip outcome={control.outcome} />}
            />
          ))}
        </LinkedItemList>
      </DetailSection>

      {canManage && isEvidenceEditable(evidence.type) && (
        <EvidenceDialog evidence={evidence} open={isEditOpen} onOpenChange={setIsEditOpen} />
      )}
    </ComplianceDetailLayout>
  );
}
