"use client";

import { useCallback, useMemo, useState, type ReactNode } from "react";
import { useTranslations } from "next-intl";
import { ArrowLeft, Info, Pencil, Plus, Trash2 } from "lucide-react";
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
import { cn } from "@/lib/utils";
import { useAssetFilterParams, useAssets, useDeleteAsset } from "../hooks/use-assets";
import { toAssetListParams } from "../hooks/register-filter-params";
import { COMPLIANCE_ROUTES } from "../lib/compliance-routes";
import {
  ASSET_CATEGORIES,
  ASSET_STATUSES,
  AssetCategorySchema,
  AssetSortBySchema,
  AssetStatus,
  AssetStatusSchema,
  type Asset,
} from "../schemas";
import { AssetDetailSheet } from "./asset-detail-sheet";
import { AssetDialog } from "./asset-dialog";
import { CiaTriple, CriticalityChip } from "./register-chips";
import { RegisterDeleteDialog } from "./register-delete-dialog";
import { RegisterLoadError } from "./register-load-error";

interface AssetColumnsOptions {
  canManage: boolean;
  onEdit: (asset: Asset) => void;
  onDelete: (asset: Asset) => void;
}

/** Columns of the asset table; a sortable column's id is the server's `sortBy` value. */
function useAssetColumns({ canManage, onEdit, onDelete }: AssetColumnsOptions) {
  const t = useTranslations("compliance.assets");

  return useMemo<ColumnDef<Asset, unknown>[]>(() => {
    const columns: ColumnDef<Asset, unknown>[] = [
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
        id: "name",
        accessorKey: "name",
        header: t("columns.name"),
        meta: { flex: true },
        cell: ({ row }) => (
          <span className="text-foreground text-sm font-medium">{row.original.name}</span>
        ),
      },
      {
        id: "category",
        accessorKey: "category",
        header: t("columns.category"),
        size: 170,
        cell: ({ row }) => (
          <span className="text-muted-foreground text-sm">
            {t(`categories.${row.original.category}`)}
          </span>
        ),
      },
      {
        id: "ownerRole",
        accessorKey: "ownerRole",
        header: t("columns.owner"),
        size: 160,
        cell: ({ row }) => <span className="text-sm">{row.original.ownerRole}</span>,
      },
      {
        id: "cia",
        header: t("columns.cia"),
        size: 110,
        enableSorting: false,
        cell: ({ row }) => (
          <CiaTriple
            confidentiality={row.original.confidentiality}
            integrity={row.original.integrity}
            availability={row.original.availability}
          />
        ),
      },
      {
        id: "criticality",
        header: t("columns.criticality"),
        size: 110,
        enableSorting: false,
        cell: ({ row }) => <CriticalityChip criticality={row.original.criticality} />,
      },
      {
        id: "status",
        accessorKey: "status",
        header: t("columns.status"),
        size: 110,
        cell: ({ row }) => (
          <span
            className={cn(
              "kazan-grid-chip",
              row.original.status === AssetStatus.RETIRED && "text-muted-foreground border-dashed"
            )}
          >
            {t(`statuses.${row.original.status}`)}
          </span>
        ),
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
 * The asset inventory: what the organization protects, each with its owner
 * role, confidentiality, integrity and availability and the criticality
 * derived from them. Search, category and status filters and the sort live
 * in the URL and run on the server. A row opens the asset's panel with the
 * risks on it. Members read; organization admins add, edit and delete.
 */
export function AssetRegister() {
  const t = useTranslations("compliance.assets");
  const { data: meResponse } = useGetMe();
  const me = meResponse?.data;
  const canManage = isOrganizationAdmin(me, me?.defaultOrganizationId);

  const [filters, setFilters] = useAssetFilterParams();
  const params = useMemo(() => toAssetListParams(filters), [filters]);
  const isNarrowed = Boolean(params.search || params.category || params.status);
  const query = useAssets(params);
  const assets = useMemo((): Asset[] => query.data?.data ?? [], [query.data?.data]);
  const selectedAsset = assets.find((asset) => asset.id === filters.selected);

  const [isDialogOpen, setIsDialogOpen] = useState(false);
  const [editing, setEditing] = useState<Asset | undefined>(undefined);
  const [deleting, setDeleting] = useState<Asset | undefined>(undefined);
  const deleteAsset = useDeleteAsset();

  const handleAdd = useCallback(() => {
    setEditing(undefined);
    setIsDialogOpen(true);
  }, []);
  const handleEdit = useCallback((asset: Asset) => {
    setEditing(asset);
    setIsDialogOpen(true);
  }, []);
  const handleDelete = useCallback((asset: Asset) => setDeleting(asset), []);
  const columns = useAssetColumns({ canManage, onEdit: handleEdit, onDelete: handleDelete });

  const sorting = useMemo(
    (): SortingState => [{ id: filters.sortBy, desc: filters.sortDirection === "desc" }],
    [filters.sortBy, filters.sortDirection]
  );
  const handleSortingChange = useCallback(
    (next: SortingState) => {
      const parsed = AssetSortBySchema.safeParse(next[0]?.id);
      if (!next[0] || !parsed.success) {
        void setFilters({ sortBy: null, sortDirection: null });
        return;
      }
      void setFilters({ sortBy: parsed.data, sortDirection: next[0].desc ? "desc" : "asc" });
    },
    [setFilters]
  );

  const categoryOptions = useMemo(
    (): SelectOption[] =>
      ASSET_CATEGORIES.map((value) => ({ value, label: t(`categories.${value}`) })),
    [t]
  );
  const statusOptions = useMemo(
    (): SelectOption[] => ASSET_STATUSES.map((value) => ({ value, label: t(`statuses.${value}`) })),
    [t]
  );

  // Bumped to empty the search box at once; its typed text is held inside it
  // until the debounce runs, so a cleared URL value alone would not reset it.
  const [searchResetSignal, setSearchResetSignal] = useState(0);
  const handleClearFilters = () => {
    setSearchResetSignal((current) => current + 1);
    void setFilters({ search: null, category: null, status: null });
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

      <div className="flex w-full flex-wrap items-center gap-2">
        <SenseySearchInput
          value={filters.search}
          onSearchChange={(value) => void setFilters({ search: value ?? null })}
          placeholder={t("filter.search")}
          resetSignal={searchResetSignal}
          className="w-full sm:w-64"
        />
        <div className="w-full sm:w-52">
          <SelectFieldStandalone
            value={filters.category ?? ""}
            onValueChange={(value) => {
              const parsed = AssetCategorySchema.safeParse(value);
              void setFilters({ category: parsed.success ? parsed.data : null });
            }}
            options={categoryOptions}
            placeholder={t("filter.categoryAll")}
            clearable
          />
        </div>
        <div className="w-full sm:w-44">
          <SelectFieldStandalone
            value={filters.status ?? ""}
            onValueChange={(value) => {
              const parsed = AssetStatusSchema.safeParse(value);
              void setFilters({ status: parsed.success ? parsed.data : null });
            }}
            options={statusOptions}
            placeholder={t("filter.statusAll")}
            clearable
          />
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
        <RegisterLoadError
          error={query.error}
          isRetrying={query.isFetching}
          onRetry={() => void query.refetch()}
        />
      ) : (
        <SenseyTable<Asset>
          columns={columns}
          data={assets}
          sorting={sorting}
          onSortingChange={handleSortingChange}
          isLoading={query.isPending}
          emptyMessage={emptyMessage}
          onRowClick={(asset) => void setFilters({ selected: asset.id })}
          rowClassName="cursor-pointer"
          virtualized={false}
          enableColumnResizing={false}
          getRowId={(row) => row.id}
        />
      )}

      <AssetDetailSheet
        asset={selectedAsset}
        open={!!selectedAsset}
        canManage={canManage}
        onOpenChange={(open) => {
          if (!open) void setFilters({ selected: null });
        }}
        onEdit={handleEdit}
      />

      {canManage && (
        <>
          <AssetDialog asset={editing} open={isDialogOpen} onOpenChange={setIsDialogOpen} />
          <RegisterDeleteDialog
            title={t("deleteTitle", { key: deleting?.key ?? "" })}
            description={t("deleteConfirm", {
              key: deleting?.key ?? "",
              name: deleting?.name ?? "",
            })}
            open={!!deleting}
            isPending={deleteAsset.isPending}
            onOpenChange={(open) => {
              if (!open) setDeleting(undefined);
            }}
            onConfirm={() => {
              if (!deleting) return;
              deleteAsset.mutate(deleting.id, {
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
