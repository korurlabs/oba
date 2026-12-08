"use client";

import { useCallback, useMemo, useState, type ReactNode } from "react";
import { useTranslations } from "next-intl";
import { ArrowLeft, Info, Plus, X } from "lucide-react";
import type { SortingState } from "@tanstack/react-table";
import { SenseySearchInput } from "@oba/shared/components/sensey-search-input";
import { SenseyTable } from "@oba/shared/components/sensey-table";
import { SelectFieldStandalone, type SelectOption } from "@oba/shared/features/form";
import { useGetMe } from "@oba/shared/features/users/hooks/use-get-me";
import { Link } from "@oba/shared/libs/i18n/navigation";
import { Button } from "@/components/ui/button";
import { InlineAlert } from "@/components/ui/inline-alert";
import { PageHeader } from "@/components/ui/page-header";
import { isOrganizationAdmin } from "@/features/updates/lib/organization-admin";
import { useAssetDetail } from "../hooks/use-assets";
import { useAssetPicker } from "../hooks/use-asset-picker";
import { useControls } from "../hooks/use-controls";
import { assetOption } from "../lib/asset-inventory";
import { useDeleteRisk, useRisks } from "../hooks/use-risks";
import { useRiskColumns } from "../hooks/use-risk-columns";
import { useRiskFilterParams } from "../hooks/use-risk-filter-params";
import { toRiskListParams } from "../hooks/register-filter-params";
import { COMPLIANCE_ROUTES } from "../lib/compliance-routes";
import { filterRisksByCell } from "../lib/risk-register";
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
import { RegisterLoadError } from "./register-load-error";
import { RiskDetailSheet } from "./risk-detail-sheet";
import { RiskDialog } from "./risk-dialog";
import { PickerLoadError } from "./picker-load-error";
import { RiskHeatMap, RiskHeatMapSkeleton } from "./risk-heat-map";

/**
 * The risk register: what can go wrong with the organization's assets, each
 * risk rated for likelihood and impact, with its treatment and status. The
 * heat map counts the listed risks per cell; a click on a cell narrows the
 * table to it in the browser. Search, status, treatment, approval, asset and
 * control filters and the sort live in the URL and run on the server. A row
 * opens the risk's panel with its controls, the requirements they meet and
 * its vulnerabilities. Members read;
 * organization admins add, edit and delete.
 */
export function RiskRegister() {
  const t = useTranslations("compliance.risks");
  const { data: meResponse } = useGetMe();
  const me = meResponse?.data;
  const canManage = isOrganizationAdmin(me, me?.defaultOrganizationId);

  const [filters, setFilters] = useRiskFilterParams();
  const params = useMemo(() => toRiskListParams(filters), [filters]);
  const query = useRisks(params);
  const risks = useMemo((): RiskListResponse[] => query.data?.data ?? [], [query.data?.data]);
  const visibleRisks = useMemo(
    () => filterRisksByCell(risks, filters.likelihood, filters.impact),
    [risks, filters.likelihood, filters.impact]
  );
  const cell =
    filters.likelihood !== null && filters.impact !== null
      ? { likelihood: filters.likelihood, impact: filters.impact }
      : null;
  const hasCell = cell !== null;
  const isNarrowed = Boolean(
    params.search ||
    params.status ||
    params.treatment ||
    params.approval ||
    params.assetId ||
    params.controlId ||
    hasCell
  );
  const selectedRisk = risks.find((risk) => risk.id === filters.selected);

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
  const assetsQuery = assetPicker.query;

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

  const statusOptions = useMemo(
    (): SelectOption[] => RISK_STATUSES.map((value) => ({ value, label: t(`statuses.${value}`) })),
    [t]
  );
  const approvalOptions = useMemo(
    (): SelectOption[] =>
      RISK_APPROVALS.map((value) => ({ value, label: t(`approvals.${value}`) })),
    [t]
  );
  const treatmentOptions = useMemo(
    (): SelectOption[] =>
      RISK_TREATMENTS.map((value) => ({ value, label: t(`treatments.${value}`) })),
    [t]
  );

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
      asset: null,
      control: null,
      likelihood: null,
      impact: null,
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
    <div className="mx-auto flex w-full max-w-6xl flex-col gap-6 px-4 py-6 sm:px-6 sm:py-8">
      <Button variant="ghost" size="sm" className="-ml-2 gap-1.5 self-start" asChild>
        <Link href={COMPLIANCE_ROUTES.score}>
          <ArrowLeft className="h-4 w-4" aria-hidden="true" />
          {t("back")}
        </Link>
      </Button>

      <PageHeader title={t("title")} description={t("subtitle")}>
        {canManage && (
          <Button size="sm" className="gap-1.5" onClick={handleAdd}>
            <Plus className="size-4" aria-hidden />
            {t("add")}
          </Button>
        )}
      </PageHeader>

      {query.isPending && <RiskHeatMapSkeleton />}
      {query.isSuccess && (
        <RiskHeatMap
          risks={risks}
          likelihood={filters.likelihood}
          impact={filters.impact}
          onCellChange={(cell) =>
            void setFilters({
              likelihood: cell?.likelihood ?? null,
              impact: cell?.impact ?? null,
            })
          }
        />
      )}

      <div className="flex w-full flex-wrap items-center gap-2">
        <SenseySearchInput
          value={filters.search}
          onSearchChange={(value) => void setFilters({ search: value ?? null })}
          placeholder={t("filter.search")}
          resetSignal={searchResetSignal}
          className="w-full sm:w-64"
        />
        <div className="w-full sm:w-44">
          <SelectFieldStandalone
            value={filters.status ?? ""}
            onValueChange={(value) => {
              const parsed = RiskStatusSchema.safeParse(value);
              void setFilters({ status: parsed.success ? parsed.data : null });
            }}
            options={statusOptions}
            placeholder={t("filter.statusAll")}
            clearable
          />
        </div>
        <div className="w-full sm:w-44">
          <SelectFieldStandalone
            value={filters.treatment ?? ""}
            onValueChange={(value) => {
              const parsed = RiskTreatmentSchema.safeParse(value);
              void setFilters({ treatment: parsed.success ? parsed.data : null });
            }}
            options={treatmentOptions}
            placeholder={t("filter.treatmentAll")}
            clearable
          />
        </div>
        <div className="w-full sm:w-44">
          <SelectFieldStandalone
            value={filters.approval ?? ""}
            onValueChange={(value) => {
              const parsed = RiskApprovalSchema.safeParse(value);
              void setFilters({ approval: parsed.success ? parsed.data : null });
            }}
            options={approvalOptions}
            placeholder={t("filter.approvalAll")}
            clearable
          />
        </div>
        <div className="w-full sm:w-56">
          <SelectFieldStandalone
            value={filters.asset ?? ""}
            onValueChange={(value) => void setFilters({ asset: value === "" ? null : value })}
            options={assetPicker.options}
            placeholder={t("filter.assetAll")}
            isLoading={assetPicker.isLoading}
            onSearchChange={assetPicker.onSearchChange}
            clearable
          />
          {(assetsQuery.isError || filteredAssetQuery.isError) && (
            <PickerLoadError
              isRetrying={assetsQuery.isFetching || filteredAssetQuery.isFetching}
              onRetry={() => {
                if (assetsQuery.isError) void assetsQuery.refetch();
                if (filteredAssetQuery.isError) void filteredAssetQuery.refetch();
              }}
            />
          )}
        </div>
        <div className="w-full sm:w-56">
          <SelectFieldStandalone
            value={filters.control ?? ""}
            onValueChange={(value) => void setFilters({ control: value === "" ? null : value })}
            options={controlOptions}
            placeholder={t("filter.controlAll")}
            isLoading={controlsQuery.isPending}
            clearable
          />
          {controlsQuery.isError && (
            <PickerLoadError
              isRetrying={controlsQuery.isFetching}
              onRetry={() => void controlsQuery.refetch()}
            />
          )}
        </div>
        {cell && (
          <Button
            variant="outline"
            size="sm"
            className="gap-1.5"
            onClick={() => void setFilters({ likelihood: null, impact: null })}
          >
            {t("filter.cell", { likelihood: cell.likelihood, impact: cell.impact })}
            <X className="size-3.5" aria-hidden />
          </Button>
        )}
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
          data={visibleRisks}
          sorting={sorting}
          onSortingChange={handleSortingChange}
          isLoading={query.isPending}
          emptyMessage={emptyMessage}
          onRowClick={(risk) => void setFilters({ selected: risk.id })}
          rowClassName="cursor-pointer"
          virtualized={false}
          enableColumnResizing={false}
          getRowId={(row) => row.id}
        />
      )}

      <RiskDetailSheet
        risk={selectedRisk}
        open={!!selectedRisk}
        canManage={canManage}
        onOpenChange={(open) => {
          if (!open) void setFilters({ selected: null });
        }}
        onEdit={handleEdit}
      />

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
                onSuccess: () => {
                  if (filters.selected === deleting.id) void setFilters({ selected: null });
                  setDeleting(undefined);
                },
              });
            }}
          />
        </>
      )}
    </div>
  );
}
