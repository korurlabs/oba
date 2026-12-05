"use client";

import { useCallback, useMemo, useState, type ReactNode } from "react";
import { useTranslations } from "next-intl";
import { ArrowLeft, Info, Pencil, Plus, Trash2, X } from "lucide-react";
import type { ColumnDef, SortingState } from "@tanstack/react-table";
import { SenseySearchInput } from "@oba/shared/components/sensey-search-input";
import { SenseyTable } from "@oba/shared/components/sensey-table";
import { SelectFieldStandalone, type SelectOption } from "@oba/shared/features/form";
import { useGetMe } from "@oba/shared/features/users/hooks/use-get-me";
import { Link } from "@oba/shared/libs/i18n/navigation";
import { Button } from "@/components/ui/button";
import { InlineAlert } from "@/components/ui/inline-alert";
import { PageHeader } from "@/components/ui/page-header";
import { isOrganizationAdmin } from "@/features/updates/lib/organization-admin";
import { useAllAssets } from "../hooks/use-assets";
import { useDeleteRisk, useRiskFilterParams, useRisks } from "../hooks/use-risks";
import { toRiskListParams } from "../hooks/register-filter-params";
import { COMPLIANCE_ROUTES } from "../lib/compliance-routes";
import { filterRisksByCell } from "../lib/risk-register";
import {
  RISK_STATUSES,
  RISK_TREATMENTS,
  RiskSortBySchema,
  RiskStatusSchema,
  RiskTreatmentSchema,
  type Risk,
} from "../schemas";
import { RegisterDeleteDialog } from "./register-delete-dialog";
import { RegisterLoadError } from "./register-load-error";
import { RiskLevelChip } from "./register-chips";
import { RiskDetailSheet } from "./risk-detail-sheet";
import { RiskDialog } from "./risk-dialog";
import { RiskHeatMap } from "./risk-heat-map";

interface RiskColumnsOptions {
  canManage: boolean;
  onEdit: (risk: Risk) => void;
  onDelete: (risk: Risk) => void;
}

/**
 * Columns of the risk register; a sortable column's id is the server's
 * `sortBy` value, so the level column sorts by score.
 */
function useRiskColumns({ canManage, onEdit, onDelete }: RiskColumnsOptions) {
  const t = useTranslations("compliance.risks");

  return useMemo<ColumnDef<Risk, unknown>[]>(() => {
    const columns: ColumnDef<Risk, unknown>[] = [
      {
        id: "key",
        accessorKey: "key",
        header: t("columns.key"),
        size: 90,
        cell: ({ row }) => (
          <span className="font-mono text-xs font-semibold whitespace-nowrap">
            {row.original.key}
          </span>
        ),
      },
      {
        id: "title",
        accessorKey: "title",
        header: t("columns.title"),
        meta: { flex: true },
        cell: ({ row }) => (
          <span className="text-foreground text-sm font-medium">{row.original.title}</span>
        ),
      },
      {
        id: "assets",
        header: t("columns.assets"),
        size: 150,
        enableSorting: false,
        cell: ({ row }) => (
          <span
            className="text-muted-foreground font-mono text-xs"
            title={row.original.assets.map((asset) => `${asset.key} ${asset.name}`).join("\n")}
          >
            {row.original.assets.map((asset) => asset.key).join(", ")}
          </span>
        ),
      },
      {
        id: "score",
        accessorKey: "score",
        header: t("columns.level"),
        size: 130,
        cell: ({ row }) => (
          <span className="flex items-center gap-2">
            <span className="font-mono text-xs tabular-nums">{row.original.score}</span>
            <RiskLevelChip level={row.original.level} />
          </span>
        ),
      },
      {
        id: "treatment",
        accessorKey: "treatment",
        header: t("columns.treatment"),
        size: 120,
        cell: ({ row }) => (
          <span className="text-sm">{t(`treatments.${row.original.treatment}`)}</span>
        ),
      },
      {
        id: "status",
        accessorKey: "status",
        header: t("columns.status"),
        size: 130,
        cell: ({ row }) => (
          <span className="kazan-grid-chip">{t(`statuses.${row.original.status}`)}</span>
        ),
      },
      {
        id: "ownerRole",
        accessorKey: "ownerRole",
        header: t("columns.owner"),
        size: 110,
        cell: ({ row }) => <span className="text-sm">{row.original.ownerRole}</span>,
      },
    ];
    if (canManage) {
      columns.push({
        id: "actions",
        header: () => <span className="sr-only">{t("columns.actions")}</span>,
        size: 90,
        enableSorting: false,
        cell: ({ row }) => (
          <div className="flex justify-end gap-1">
            <Button
              variant="ghost"
              size="icon"
              aria-label={t("editTitle", { key: row.original.key })}
              onClick={(event) => {
                event.stopPropagation();
                onEdit(row.original);
              }}
            >
              <Pencil className="size-4" aria-hidden />
            </Button>
            <Button
              variant="ghost"
              size="icon"
              aria-label={t("deleteTitle", { key: row.original.key })}
              onClick={(event) => {
                event.stopPropagation();
                onDelete(row.original);
              }}
            >
              <Trash2 className="size-4" aria-hidden />
            </Button>
          </div>
        ),
      });
    }
    return columns;
  }, [t, canManage, onEdit, onDelete]);
}

/**
 * The risk register: what can go wrong with the organization's assets, each
 * risk rated for likelihood and impact, with its treatment and status. The
 * heat map counts the listed risks per cell; a click on a cell narrows the
 * table to it in the browser. Search, status, treatment and asset filters
 * and the sort live in the URL and run on the server. A row opens the risk's
 * panel with its derived controls and vulnerabilities. Members read;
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
  const risks = useMemo((): Risk[] => query.data?.data ?? [], [query.data?.data]);
  const visibleRisks = useMemo(
    () => filterRisksByCell(risks, filters.likelihood, filters.impact),
    [risks, filters.likelihood, filters.impact]
  );
  const hasCell = filters.likelihood !== null && filters.impact !== null;
  const isNarrowed = Boolean(
    params.search || params.status || params.treatment || params.assetId || hasCell
  );
  const selectedRisk = risks.find((risk) => risk.id === filters.selected);

  const assetsQuery = useAllAssets();
  const assetOptions = useMemo(
    (): SelectOption[] =>
      (assetsQuery.data?.data ?? []).map((asset) => ({
        value: asset.id,
        label: `${asset.key} · ${asset.name}`,
      })),
    [assetsQuery.data?.data]
  );

  const [isDialogOpen, setIsDialogOpen] = useState(false);
  const [editing, setEditing] = useState<Risk | undefined>(undefined);
  const [deleting, setDeleting] = useState<Risk | undefined>(undefined);
  const deleteRisk = useDeleteRisk();

  const handleAdd = useCallback(() => {
    setEditing(undefined);
    setIsDialogOpen(true);
  }, []);
  const handleEdit = useCallback((risk: Risk) => {
    setEditing(risk);
    setIsDialogOpen(true);
  }, []);
  const handleDelete = useCallback((risk: Risk) => setDeleting(risk), []);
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
      asset: null,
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
        <Link href={COMPLIANCE_ROUTES.field}>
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

      {!query.isError && !query.isPending && (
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
        <div className="w-full sm:w-56">
          <SelectFieldStandalone
            value={filters.asset ?? ""}
            onValueChange={(value) => void setFilters({ asset: value === "" ? null : value })}
            options={assetOptions}
            placeholder={t("filter.assetAll")}
            isLoading={assetsQuery.isPending}
            clearable
          />
        </div>
        {hasCell && (
          <Button
            variant="outline"
            size="sm"
            className="gap-1.5"
            onClick={() => void setFilters({ likelihood: null, impact: null })}
          >
            {t("filter.cell", { likelihood: filters.likelihood!, impact: filters.impact! })}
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
        <RegisterLoadError
          error={query.error}
          isRetrying={query.isFetching}
          onRetry={() => void query.refetch()}
        />
      ) : (
        <SenseyTable<Risk>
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
