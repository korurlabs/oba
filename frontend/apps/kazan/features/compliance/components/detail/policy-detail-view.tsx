"use client";

import { useState } from "react";
import { useTranslations } from "next-intl";
import { Pencil, Trash2 } from "lucide-react";
import { useDateFormat } from "@oba/shared/i18n/use-date-format";
import { formatMemberPositions } from "@oba/shared/features/organizations/lib/member-positions";
import { MentionedInPanel } from "@oba/shared/features/mentions";
import { useGetMe } from "@oba/shared/features/users/hooks/use-get-me";
import { useRouter } from "@oba/shared/libs/i18n/navigation";
import { Button } from "@oba/ui/sky/button";
import { isOrganizationAdmin } from "@/features/updates/lib/organization-admin";
import { useDeletePolicy, usePolicyByKey, usePolicyDetail } from "../../hooks/use-policies";
import { COMPLIANCE_ROUTES, controlHref } from "../../lib/compliance-routes";
import { NO_VALUE } from "../../lib/display";
import { reviewerName } from "../../lib/risk-review";
import { ControlOutcomeChip } from "../control-outcome-chip";
import { DetailRow } from "../detail-row";
import { PolicyDialog } from "../policy-dialog";
import { RegisterDeleteDialog } from "../register-delete-dialog";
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

/**
 * A policy's page: its owner, the owner's positions and dates in the properties column, its text
 * rendered from Markdown, the controls it covers, each a link to the
 * control's page, and what mentions the policy. The row carries no text and no
 * controls, so the page reads the policy by id once its key found it. What
 * mentions it needs only that id, so it also shows when the text cannot be
 * read. Admins edit or delete it; after a delete the page goes back to the
 * register.
 */
export function PolicyDetailView({ policyKey }: { policyKey: string }) {
  const t = useTranslations("compliance.policies");
  const tDetail = useTranslations("compliance.detail");
  const tCommon = useTranslations("common");
  const tPositions = useTranslations("memberPositions");
  const { formatDate } = useDateFormat();
  const router = useRouter();
  const { data: meResponse } = useGetMe();
  const me = meResponse?.data;
  const canManage = isOrganizationAdmin(me, me?.defaultOrganizationId);
  const [isEditOpen, setIsEditOpen] = useState(false);
  const [isDeleteOpen, setIsDeleteOpen] = useState(false);
  // Once deleted, the policy is no longer looked up, so the page does not
  // flash its not-found state while it moves back to the register.
  const [isDeleted, setIsDeleted] = useState(false);
  const deletePolicy = useDeletePolicy();

  const query = usePolicyByKey(policyKey);
  const policy = query.data?.data?.[0];
  const detailQuery = usePolicyDetail(policy?.id, { enabled: !isDeleted });
  const detail = detailQuery.data?.data;
  const register: DetailRegister = { href: COMPLIANCE_ROUTES.policies, label: t("title") };

  if (isDeleted) return null;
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
  if (!policy) return <DetailNotFound register={register} />;

  return (
    <ComplianceDetailLayout
      register={register}
      itemKey={policy.key}
      title={policy.title}
      subtitle={t("ownedBy", { owner: reviewerName(policy.owner) })}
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
              {t("edit")}
            </Button>
            <Button
              variant="outline"
              size="sm"
              className="text-destructive gap-1.5"
              onClick={() => setIsDeleteOpen(true)}
            >
              <Trash2 className="size-4" aria-hidden />
              {tCommon("delete")}
            </Button>
          </>
        )
      }
      properties={
        <>
          <DetailRow label={t("columns.owner")}>{reviewerName(policy.owner)}</DetailRow>
          <DetailRow label={t("columns.position")}>
            {formatMemberPositions(policy.ownerPositions, tPositions) || NO_VALUE}
          </DetailRow>
          <DetailRow label={tDetail("updatedAt")}>{formatDate(policy.updatedAt)}</DetailRow>
          <DetailRow label={tDetail("createdAt")}>{formatDate(policy.createdAt)}</DetailRow>
        </>
      }
    >
      {detailQuery.isError ? (
        <RegisterLoadError
          isRetrying={detailQuery.isFetching}
          onRetry={() => void detailQuery.refetch()}
        />
      ) : !detail ? (
        <LinkedItemsSkeleton />
      ) : (
        <>
          <DetailMarkdown title={t("detail.text")} markdown={detail.body} mentions />
          <DetailSection
            title={t("detail.controls")}
            empty={t("detail.noControls")}
            isEmpty={detail.controls.length === 0}
          >
            <LinkedItemList>
              {detail.controls.map((control) => (
                <LinkedItemRow
                  key={control.id}
                  link={<ItemKeyLink href={controlHref(control.key)}>{control.key}</ItemKeyLink>}
                  name={control.name}
                  trailing={<ControlOutcomeChip outcome={control.outcome} />}
                />
              ))}
            </LinkedItemList>
          </DetailSection>
        </>
      )}

      <MentionedInPanel type="COMPLIANCE_POLICY" id={policy.id} />

      {canManage && (
        <>
          <PolicyDialog policy={policy} open={isEditOpen} onOpenChange={setIsEditOpen} />
          <RegisterDeleteDialog
            title={t("deleteTitle", { key: policy.key })}
            description={t("deleteConfirm", { key: policy.key })}
            open={isDeleteOpen}
            isPending={deletePolicy.isPending}
            onOpenChange={setIsDeleteOpen}
            onConfirm={() =>
              deletePolicy.mutate(policy.id, {
                onSuccess: () => {
                  setIsDeleted(true);
                  router.push(COMPLIANCE_ROUTES.policies);
                },
              })
            }
          />
        </>
      )}
    </ComplianceDetailLayout>
  );
}
