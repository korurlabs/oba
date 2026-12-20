"use client";

import { useCallback, useMemo, useState, type ReactNode } from "react";
import { useTranslations } from "next-intl";
import { ArrowLeft, Info, Plus } from "lucide-react";
import type { SortingState } from "@tanstack/react-table";
import { SenseySearchInput } from "@oba/shared/components/sensey-search-input";
import { SenseyTable } from "@oba/shared/components/sensey-table";
import type { SelectOption } from "@oba/shared/features/form";
import { useGetMe } from "@oba/shared/features/users/hooks/use-get-me";
import { Link, useRouter } from "@oba/shared/libs/i18n/navigation";
import { Button } from "@oba/ui/sky/button";
import { InlineAlert } from "@/components/ui/inline-alert";
import { PageHeading } from "@oba/ui/sky/page-heading";
import { isOrganizationAdmin } from "@/features/updates/lib/organization-admin";
import { useOrganizationMembers } from "@/features/users/hooks/use-organization-members";
import { useAssetDetail } from "../hooks/use-assets";
import { useAssetPicker } from "../hooks/use-asset-picker";
import { useControls } from "../hooks/use-controls";
import { useLegacyRiskRedirect } from "../hooks/use-legacy-selected-redirect";
import { assetOption } from "../lib/asset-inventory";
import { ownerFilterOptions } from "../lib/risk-review";
import { useDeleteRisk, useRisks } from "../hooks/use-risks";
import { useRiskColumns } from "../hooks/use-risk-columns";
import { useRiskFilterParams } from "../hooks/use-risk-filter-params";
import { toRiskListParams } from "../hooks/register-filter-params";
import { COMPLIANCE_ROUTES, riskHref } from "../lib/compliance-routes";
import {
  RISK_APPROVALS,
  RISK_STATUSES,
  RISK_TREATMENTS,
  RiskApprovalSchema,
  RiskSortBySchema,
  RiskStatusSchema,
  RiskTreatmentSchema,
  type RiskListResponse,
} from "../schemas";
import { RegisterDeleteDialog } from "./register-delete-dialog";
import { RegisterFilterPanel, type RegisterFilterField } from "./register-filter-panel";
import { RegisterLoadError } from "./register-load-error";
import { RiskDialog } from "./risk-dialog";

/** The values of the review filter: the risks due for review, or the others. */
const REVIEW_OVERDUE = "overdue";
const REVIEW_ON_SCHEDULE = "onSchedule";

/**
 * The risk register: what can go wrong with the organization's assets, each
 * risk rated for likelihood and impact, with its treatment and status.
 * Search, the status, treatment, approval, owner, asset, control and review
 * filters and the sort live in the URL and run on the server. A row leads to the risk's page
 * with its controls, the requirements they meet and its vulnerabilities.
 * Members read; organization admins add, edit and delete.
 */
export function RiskRegister() {
  const t = useTranslations("compliance.risks");
  const { data: meResponse } = useGetMe();
  const me = meResponse?.data;
  const canManage = isOrganizationAdmin(me, me?.defaultOrganizationId);
  const router = useRouter();
  useLegacyRiskRedirect();

  const [filters, setFilters] = useRiskFilterParams();
  const params = useMemo(() => toRiskListParams(filters), [filters]);
  const query = useRisks(params);
  const risks = useMemo((): RiskListResponse[] => query.data?.data ?? [], [query.data?.data]);
  const isNarrowed = Boolean(
    params.search ||
    params.status ||
    params.treatment ||
    params.approval ||
    params.ownerId ||
    params.assetId ||
    params.controlId ||
    params.reviewOverdue !== undefined
  );

  // The filtered asset is read by id, so a link to it shows its label
  // whatever page of the inventory the picker holds.
  const filteredAssetQuery = useAssetDetail(filters.asset);
  const filteredAsset = filteredAssetQuery.data?.data;
  const filteredAssetOptions = useMemo(
    (): SelectOption[] => (filteredAsset ? [assetOption(filteredAsset)] : []),
    [filteredAsset]
  );
  const selectedAssetIds = useMemo(() => (filters.asset ? [filters.asset] : []), [filters.asset]);
  const assetPicker = useAssetPicker({
    selectedIds: selectedAssetIds,
    known: filteredAssetOptions,
  });

  // The organization's members are few and not paged, so the filter offers all of them.
  const membersQuery = useOrganizationMembers();
  const ownerOptions = useMemo(
    (): SelectOption[] => ownerFilterOptions(membersQuery.data?.data ?? []),
    [membersQuery.data?.data]
  );

  // The organization's controls are few and not paged, so the filter offers all of them.
  const controlsQuery = useControls();
  const controlOptions = useMemo(
    (): SelectOption[] =>
      (controlsQuery.data?.data ?? []).map((control) => ({
        value: control.id,
        label: `${control.key} · ${control.name}`,
      })),
    [controlsQuery.data?.data]
  );

  const [isDialogOpen, setIsDialogOpen] = useState(false);
  const [editing, setEditing] = useState<RiskListResponse | undefined>(undefined);
  const [deleting, setDeleting] = useState<RiskListResponse | undefined>(undefined);
  const deleteRisk = useDeleteRisk();

  const handleAdd = useCallback(() => {
    setEditing(undefined);
    setIsDialogOpen(true);
  }, []);
  const handleEdit = useCallback((risk: RiskListResponse) => {
    setEditing(risk);
    setIsDialogOpen(true);
  }, []);
  const handleDelete = useCallback((risk: RiskListResponse) => setDeleting(risk), []);
  const columns = useRiskColumns({ canManage, onEdit: handleEdit, onDelete: handleDelete });

  const sorting = useMemo(
    (): SortingState => [{ id: filters.sortBy, desc: filters.sortDirection === "desc" }],
    [filters.sortBy, filters.sortDirection]
  );
  const handleSortingChange = useCallback(
    (next: SortingState) => {
      const parsed = RiskSortBySchema.safeParse(next[0]?.id);
      if (!next[0] || !parsed.success) {
        void setFilters({ sortBy: null, sortDirection: null });
        return;
      }
      void setFilters({ sortBy: parsed.data, sortDirection: next[0].desc ? "desc" : "asc" });
    },
    [setFilters]
  );

  const filterFields = useMemo((): RegisterFilterField[] => {
    const toOptions = <V extends string>(values: readonly V[], label: (value: V) => string) =>
      values.map((value) => ({ value, label: label(value) }));
    return [
      {
        key: "status",
        label: t("filter.status"),
        options: toOptions(RISK_STATUSES, (value) => t(`statuses.${value}`)),
        chosen: filters.status,
        onChange: (value) => {
          const parsed = RiskStatusSchema.safeParse(value);
          void setFilters({ status: parsed.success ? parsed.data : null });
        },
      },
      {
        key: "treatment",
        label: t("filter.treatment"),
        options: toOptions(RISK_TREATMENTS, (value) => t(`treatments.${value}`)),
        chosen: filters.treatment,
        onChange: (value) => {
          const parsed = RiskTreatmentSchema.safeParse(value);
          void setFilters({ treatment: parsed.success ? parsed.data : null });
        },
      },
      {
        key: "approval",
        label: t("filter.approval"),
        options: toOptions(RISK_APPROVALS, (value) => t(`approvals.${value}`)),
        chosen: filters.approval,
        onChange: (value) => {
          const parsed = RiskApprovalSchema.safeParse(value);
          void setFilters({ approval: parsed.success ? parsed.data : null });
        },
      },
      {
        key: "owner",
        label: t("filter.owner"),
        options: ownerOptions,
        chosen: filters.owner,
        onChange: (value) => void setFilters({ owner: value }),
        search: { isLoading: membersQuery.isPending, isError: membersQuery.isError },
      },
      {
        key: "asset",
        label: t("filter.asset"),
        options: assetPicker.options,
        chosen: filters.asset,
        onChange: (value) => void setFilters({ asset: value }),
        search: {
          onSearchChange: assetPicker.onSearchChange,
          isLoading: assetPicker.isLoading,
          isError: assetPicker.query.isError || filteredAssetQuery.isError,
        },
      },
      {
        key: "control",
        label: t("filter.control"),
        options: controlOptions,
        chosen: filters.control,
        onChange: (value) => void setFilters({ control: value }),
        search: { isLoading: controlsQuery.isPending, isError: controlsQuery.isError },
      },
      {
        key: "reviewOverdue",
        label: t("filter.review"),
        options: [
          { value: REVIEW_OVERDUE, label: t("filter.reviewOverdue") },
          { value: REVIEW_ON_SCHEDULE, label: t("filter.reviewOnSchedule") },
        ],
        chosen:
          filters.reviewOverdue === null
            ? null
            : filters.reviewOverdue
              ? REVIEW_OVERDUE
              : REVIEW_ON_SCHEDULE,
        onChange: (value) => {
          const reviewOverdue =
            value === REVIEW_OVERDUE ? true : value === REVIEW_ON_SCHEDULE ? false : null;
          void setFilters({ reviewOverdue });
        },
      },
    ];
  }, [
    t,
    filters.status,
    filters.treatment,
    filters.approval,
    filters.owner,
    filters.asset,
    filters.control,
    filters.reviewOverdue,
    setFilters,
    assetPicker.options,
    assetPicker.onSearchChange,
    assetPicker.isLoading,
    assetPicker.query.isError,
    filteredAssetQuery.isError,
    ownerOptions,
    membersQuery.isPending,
    membersQuery.isError,
    controlOptions,
    controlsQuery.isPending,
    controlsQuery.isError,
  ]);

  // Bumped to empty the search box at once; its typed text is held inside it
  // until the debounce runs, so a cleared URL value alone would not reset it.
  const [searchResetSignal, setSearchResetSignal] = useState(0);
  const handleClearFilters = () => {
    setSearchResetSignal((current) => current + 1);
    void setFilters({
      search: null,
      status: null,
      treatment: null,
      approval: null,
      owner: null,
      asset: null,
      control: null,
      reviewOverdue: null,
    });
  };

  const emptyMessage: ReactNode = (
    <div className="flex flex-col items-center gap-2 px-4 py-12 text-center">
      <span className="text-foreground text-sm font-semibold">
        {isNarrowed ? t("emptyFiltered") : t("empty")}
      </span>
      {!isNarrowed && (
        <span className="text-muted-foreground text-sm">{t("emptyDescription")}</span>
      )}
      {isNarrowed && (
        <Button variant="outline" size="sm" className="mt-2" onClick={handleClearFilters}>
          {t("filter.clear")}
        </Button>
      )}
    </div>
  );

  return (
    <div className="flex w-full flex-col gap-6 px-4 py-6 sm:px-6 sm:py-8">
      <Button variant="ghost" size="sm" className="-ml-2 gap-1.5 self-start" asChild>
        <Link href={COMPLIANCE_ROUTES.score}>
          <ArrowLeft className="h-4 w-4" aria-hidden="true" />
          {t("back")}
        </Link>
      </Button>

      <PageHeading title={t("title")} description={t("subtitle")} />

      <div className="flex w-full items-center gap-2">
        <SenseySearchInput
          value={filters.search}
          onSearchChange={(value) => void setFilters({ search: value ?? null })}
          placeholder={t("filter.search")}
          resetSignal={searchResetSignal}
          className="w-full sm:w-64"
        />
        <div className="ml-auto flex shrink-0 items-center gap-2">
          <RegisterFilterPanel
            fields={filterFields}
            onClearAll={() =>
              void setFilters({
                status: null,
                treatment: null,
                approval: null,
                owner: null,
                asset: null,
                control: null,
                reviewOverdue: null,
              })
            }
          />
          {canManage && (
            <Button className="shrink-0 gap-1.5" onClick={handleAdd}>
              <Plus className="size-4" aria-hidden />
              {t("add")}
            </Button>
          )}
        </div>
      </div>

      {!canManage && (
        <InlineAlert
          variant="info"
          icon={<Info aria-hidden="true" />}
          description={t("readOnly")}
        />
      )}

      {query.isError ? (
        <RegisterLoadError isRetrying={query.isFetching} onRetry={() => void query.refetch()} />
      ) : (
        <SenseyTable<RiskListResponse>
          columns={columns}
          data={risks}
          sorting={sorting}
          onSortingChange={handleSortingChange}
          isLoading={query.isPending}
          emptyMessage={emptyMessage}
          onRowClick={(risk) => router.push(riskHref(risk.key))}
          rowClassName="cursor-pointer"
          virtualized={false}
          enableColumnResizing={false}
          getRowId={(row) => row.id}
        />
      )}

      {canManage && (
        <>
          <RiskDialog risk={editing} open={isDialogOpen} onOpenChange={setIsDialogOpen} />
          <RegisterDeleteDialog
            title={t("deleteTitle", { key: deleting?.key ?? "" })}
            description={t("deleteConfirm", { key: deleting?.key ?? "" })}
            open={!!deleting}
            isPending={deleteRisk.isPending}
            onOpenChange={(open) => {
              if (!open) setDeleting(undefined);
            }}
            onConfirm={() => {
              if (!deleting) return;
              deleteRisk.mutate(deleting.id, {
                onSuccess: () => setDeleting(undefined),
              });
            }}
          />
        </>
      )}
    </div>
  );
}
