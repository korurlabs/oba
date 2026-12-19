"use client";

import { Badge } from "@oba/ui/sky/badge";
import { useCallback, useMemo, useState } from "react";
import { useTranslations } from "next-intl";
import { Pencil, Trash2 } from "lucide-react";
import { useDateFormat } from "@oba/shared/i18n/use-date-format";
import { useGetMe } from "@oba/shared/features/users/hooks/use-get-me";
import { useRouter } from "@oba/shared/libs/i18n/navigation";
import { Button } from "@/components/ui/button";
import { Skeleton } from "@/components/ui/skeleton";
import { useAllTickets } from "@/features/all-tickets/hooks/use-all-tickets";
import type { AllTicketListResponse } from "@/features/all-tickets/schemas";
import { TicketStatusIcon } from "@/features/tickets/components/ticket-status-icon";
import { ticketKeyPath } from "@/features/tickets/lib/ticket-route-params";
import { isOrganizationAdmin } from "@/features/updates/lib/organization-admin";
import { useAssetDetail } from "../../hooks/use-assets";
import {
  useControl,
  useControlByKey,
  useSetControlOutcome,
  useSetControlStatus,
} from "../../hooks/use-controls";
import { useEvidenceOfControl } from "../../hooks/use-evidence";
import { usePoliciesOfControl } from "../../hooks/use-policies";
import { useRisksOfControl } from "../../hooks/use-risks";
import { useRequirements } from "../../hooks/use-statement-of-applicability";
import {
  COMPLIANCE_ROUTES,
  assetHref,
  evidenceHref,
  policyHref,
  requirementHref,
  riskHref,
} from "../../lib/compliance-routes";
import { NO_VALUE } from "../../lib/display";
import { ISO_REQUIREMENTS_PARAMS } from "../../lib/control-requirements";
import {
  type ControlListResponse,
  type EvidenceListResponse,
  type PolicyListResponse,
  type RiskListResponse,
} from "../../schemas";
import { ControlDeleteDialog } from "../control-delete-dialog";
import { ControlDialog } from "../control-dialog";
import { ControlOutcomeChip } from "../control-outcome-chip";
import { ControlRequirementChips } from "../control-requirement-chips";
import { ControlOutcomeSelect, ControlStatusSelect } from "../control-row-selects";
import { DetailRow } from "../detail-row";
import { CriticalityChip, RiskLevelChip } from "../register-chips";
import { RegisterLoadError } from "../register-load-error";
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
  LinkedItemsSkeleton,
  LinkedQuerySection,
  type DetailRegister,
} from "./compliance-detail-layout";
import { ItemKeyLink } from "./item-link";

/**
 * The ISO 27001 requirements the control serves. The control holds only
 * their ids, so they are named from the Statement of Applicability, which
 * the requirements page reads under the same key.
 */
function ControlRequirements({
  requirementIds,
}: {
  requirementIds: readonly string[] | undefined;
}) {
  const t = useTranslations("compliance.detail");
  const query = useRequirements(ISO_REQUIREMENTS_PARAMS, { enabled: !!requirementIds });
  const requirements = useMemo(() => {
    const ids = new Set(requirementIds);
    return (query.data?.data ?? []).filter((requirement) => ids.has(requirement.id));
  }, [query.data?.data, requirementIds]);

  return (
    <DetailSection title={t("requirements")}>
      {!requirementIds || query.isPending ? (
        <LinkedItemsSkeleton />
      ) : query.isError ? (
        <RegisterLoadError isRetrying={query.isFetching} onRetry={() => void query.refetch()} />
      ) : requirements.length === 0 ? (
        <p className="text-muted-foreground text-sm">{t("noRequirements")}</p>
      ) : (
        <LinkedItemList>
          {requirements.map((requirement) => (
            <LinkedItemRow
              key={requirement.id}
              link={
                <ItemKeyLink href={requirementHref(requirement.code)}>
                  {requirement.code}
                </ItemKeyLink>
              }
              name={requirement.title}
              lang="en"
              trailing={<RequirementStatusChip status={requirement.status} />}
            />
          ))}
        </LinkedItemList>
      )}
    </DetailSection>
  );
}

/** One asset the control protects, read by id, since the control holds only the ids. */
function ControlAssetRow({ assetId }: { assetId: string }) {
  const query = useAssetDetail(assetId);
  const asset = query.data?.data;
  if (query.isError) {
    return (
      <li className="py-2">
        <RegisterLoadError isRetrying={query.isFetching} onRetry={() => void query.refetch()} />
      </li>
    );
  }
  if (!asset) {
    return (
      <li className="py-2" aria-busy="true">
        <Skeleton className="h-6 w-full" />
      </li>
    );
  }
  return (
    <LinkedItemRow
      link={
        <ItemKeyLink href={assetHref(asset.key ?? asset.id)}>{asset.key ?? NO_VALUE}</ItemKeyLink>
      }
      name={asset.name}
      trailing={<CriticalityChip criticality={asset.criticality} />}
    />
  );
}

function ControlAssets({ assetIds }: { assetIds: readonly string[] | undefined }) {
  const t = useTranslations("compliance.detail");
  return (
    <DetailSection title={t("assets")} empty={t("noAssets")} isEmpty={assetIds?.length === 0}>
      {!assetIds ? (
        <LinkedItemsSkeleton />
      ) : (
        <LinkedItemList>
          {assetIds.map((assetId) => (
            <ControlAssetRow key={assetId} assetId={assetId} />
          ))}
        </LinkedItemList>
      )}
    </DetailSection>
  );
}

/** The sections of the items linked to a control, each read through the list filtered by it. */
function ControlLinks({ control }: { control: ControlListResponse }) {
  const t = useTranslations("compliance.detail");
  const tPolicies = useTranslations("compliance.policies.covering");
  const risksQuery = useRisksOfControl(control.id);
  const policiesQuery = usePoliciesOfControl(control.id);
  const evidenceQuery = useEvidenceOfControl(control.id);
  const ticketParams = useMemo(() => ({ controlId: control.id }), [control.id]);
  const ticketsQuery = useAllTickets(ticketParams);

  return (
    <>
      <LinkedQuerySection<RiskListResponse>
        title={t("risks")}
        empty={t("noRisks")}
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
      <LinkedQuerySection<PolicyListResponse>
        title={tPolicies("title")}
        empty={tPolicies("empty")}
        query={policiesQuery}
        renderItem={(policy) => (
          <LinkedItemRow
            key={policy.id}
            link={<ItemKeyLink href={policyHref(policy.key)}>{policy.key}</ItemKeyLink>}
            name={policy.title}
          />
        )}
      />
      <LinkedQuerySection<EvidenceListResponse>
        title={t("evidence")}
        empty={t("noEvidence")}
        query={evidenceQuery}
        renderItem={(evidence) => (
          <LinkedItemRow
            key={evidence.id}
            link={<ItemKeyLink href={evidenceHref(evidence.key)}>{evidence.key}</ItemKeyLink>}
            name={evidence.title}
          />
        )}
      />
      <LinkedQuerySection<AllTicketListResponse>
        title={t("tickets")}
        empty={t("noTickets")}
        query={ticketsQuery}
        renderItem={(ticket) => (
          <LinkedItemRow
            key={ticket.id}
            link={<ItemKeyLink href={ticketKeyPath(ticket.key)}>{ticket.key}</ItemKeyLink>}
            name={ticket.title}
            trailing={<TicketStatusIcon status={ticket.status} size={14} />}
          />
        )}
      />
    </>
  );
}

/**
 * A control's page: its category, weight, outcome and status in the
 * properties column (an admin changes outcome and status there), its
 * description and expected state as Markdown, and what it is linked to, each
 * a link to its page: the requirements it serves, the assets it protects,
 * the risks it treats, the policies that cover it, the evidence that proves
 * it and the tickets that carry out its work. The control is found by its
 * key and read by id, since only the detail carries its links and every save
 * updates it. Admins edit and delete it; after a delete the page goes back
 * to the register.
 */
export function ControlDetailView({ controlKey }: { controlKey: string }) {
  const t = useTranslations("compliance");
  const tDetail = useTranslations("compliance.detail");
  const { formatDate } = useDateFormat();
  const router = useRouter();
  const { data: meResponse } = useGetMe();
  const me = meResponse?.data;
  const canManage = isOrganizationAdmin(me, me?.defaultOrganizationId);
  const [isEditOpen, setIsEditOpen] = useState(false);
  const [isDeleteOpen, setIsDeleteOpen] = useState(false);
  // Once deleted, the control is no longer read, so the page does not flash
  // its not-found state while it moves back to the register.
  const [isDeleted, setIsDeleted] = useState(false);

  const keyQuery = useControlByKey(controlKey);
  const found = keyQuery.data?.data?.[0];
  const detailQuery = useControl(found?.id, { enabled: !isDeleted });
  const detail = detailQuery.data?.data;
  // The detail is the copy every save answers with, so it wins over the row the key found.
  const control: ControlListResponse | undefined = detail ?? found;

  const setOutcome = useSetControlOutcome();
  const setStatus = useSetControlStatus();
  const isSaving = setOutcome.isPending || setStatus.isPending;
  const handleDeleted = useCallback(() => {
    setIsDeleted(true);
    router.push(COMPLIANCE_ROUTES.controls);
  }, [router]);

  const register: DetailRegister = { href: COMPLIANCE_ROUTES.controls, label: t("controls.title") };

  if (isDeleted) return null;
  if (keyQuery.isError) {
    return (
      <DetailLoadError
        register={register}
        isRetrying={keyQuery.isFetching}
        onRetry={() => void keyQuery.refetch()}
      />
    );
  }
  if (keyQuery.isPending) return <DetailLoading register={register} />;
  if (!control) return <DetailNotFound register={register} />;

  return (
    <ComplianceDetailLayout
      register={register}
      itemKey={control.key}
      title={control.name}
      subtitle={
        <span className="flex flex-wrap items-center gap-x-3 gap-y-1">
          <span>{t(`categories.${control.category ?? "NONE"}`)}</span>
          <ControlRequirementChips controlId={control.id} />
        </span>
      }
      actions={
        canManage && (
          <>
            <Button
              variant="outline"
              size="sm"
              className="gap-1.5"
              onClick={() => setIsEditOpen(true)}
            >
              <Pencil className="size-4" aria-hidden />
              {t("controls.edit")}
            </Button>
            <Button
              variant="outline"
              size="sm"
              className="text-destructive gap-1.5"
              onClick={() => setIsDeleteOpen(true)}
            >
              <Trash2 className="size-4" aria-hidden />
              {t("controls.delete")}
            </Button>
          </>
        )
      }
      properties={
        <>
          <DetailRow label={t("controls.fields.category")}>
            {t(`categories.${control.category ?? "NONE"}`)}
          </DetailRow>
          <DetailRow label={t("controls.columns.weight")}>
            <Badge variant="muted" className="min-w-5 px-1 tabular-nums">
              {control.weight}
            </Badge>
          </DetailRow>
          <DetailRow label={t("controls.columns.outcome")}>
            {canManage ? (
              <ControlOutcomeSelect
                value={control.outcome}
                controlName={control.name}
                disabled={isSaving}
                onChange={(outcome) => setOutcome.mutate({ controlId: control.id, outcome })}
              />
            ) : (
              <ControlOutcomeChip outcome={control.outcome} />
            )}
          </DetailRow>
          <DetailRow label={t("controls.columns.status")}>
            {canManage ? (
              <ControlStatusSelect
                value={control.status}
                controlName={control.name}
                disabled={isSaving}
                onChange={(status) => setStatus.mutate({ controlId: control.id, status })}
              />
            ) : (
              <Badge variant="outline">{t(`statuses.${control.status}`)}</Badge>
            )}
          </DetailRow>
          <DetailRow label={tDetail("updatedAt")}>{formatDate(control.updatedAt)}</DetailRow>
        </>
      }
    >
      <DetailMarkdown title={t("controls.fields.description")} markdown={control.description} />
      <DetailMarkdown title={t("controls.fields.expected")} markdown={control.expected} />

      {detailQuery.isError ? (
        <RegisterLoadError
          isRetrying={detailQuery.isFetching}
          onRetry={() => void detailQuery.refetch()}
        />
      ) : (
        <>
          <ControlRequirements requirementIds={detail?.requirementIds} />
          <ControlAssets assetIds={detail?.assetIds} />
        </>
      )}
      <ControlLinks control={control} />

      {canManage && (
        <>
          <ControlDialog control={control} open={isEditOpen} onOpenChange={setIsEditOpen} />
          <ControlDeleteDialog
            control={control}
            open={isDeleteOpen}
            onOpenChange={setIsDeleteOpen}
            onDeleted={handleDeleted}
          />
        </>
      )}
    </ComplianceDetailLayout>
  );
}
