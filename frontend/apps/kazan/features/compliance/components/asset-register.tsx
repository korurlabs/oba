"use client";

import { useCallback, useEffect, useMemo, useState, type ReactNode } from "react";
import { useTranslations } from "next-intl";
import { toast } from "sonner";
import { ArrowLeft, Info, Plus } from "lucide-react";
import type { RowSelectionState, SortingState } from "@tanstack/react-table";
import { SenseySearchInput } from "@oba/shared/components/sensey-search-input";
import { SenseyTable, type SenseyTablePaginationConfig } from "@oba/shared/components/sensey-table";
import { SelectFieldStandalone, type SelectOption } from "@oba/shared/features/form";
import { useGetMe } from "@oba/shared/features/users/hooks/use-get-me";
import { Link } from "@oba/shared/libs/i18n/navigation";
import { Button } from "@/components/ui/button";
import { InlineAlert } from "@/components/ui/inline-alert";
import { PageHeader } from "@/components/ui/page-header";
import { Tabs, TabsList, TabsTrigger } from "@/components/ui/tabs";
import { isOrganizationAdmin } from "@/features/updates/lib/organization-admin";
import { useAssetDetail, useAssets, useDeleteAsset } from "../hooks/use-assets";
import { useAssetColumns } from "../hooks/use-asset-columns";
import { useAssetFilterParams } from "../hooks/use-asset-filter-params";
import { useNewFindCount } from "../hooks/use-discovery";
import { toAssetListParams } from "../hooks/register-filter-params";
import { assetLabel } from "../lib/asset-inventory";
import { isDiscoveredAsset } from "../lib/asset-review";
import { assetErrorKey } from "../lib/register-errors";
import { COMPLIANCE_ROUTES } from "../lib/compliance-routes";
import {
  ASSET_CATEGORIES,
  ASSET_DISCOVERY_STATUSES,
  ASSET_PAGE_SIZE_OPTIONS,
  ASSET_RESOURCE_TYPES,
  ASSET_SOURCES,
  ASSET_STATUSES,
  ASSET_TABS,
  AssetCategorySchema,
  AssetDiscoveryStatus,
  AssetDiscoveryStatusSchema,
  AssetResourceTypeSchema,
  AssetSource,
  AssetSourceSchema,
  AssetSortBy,
  AssetSortBySchema,
  AssetStatusSchema,
  AssetTab,
  AssetTabSchema,
  SortDirection,
  type AssetListResponse,
} from "../schemas";
import { AssetDetailSheet } from "./asset-detail-sheet";
import { AssetDialog } from "./asset-dialog";
import { AssetReviewDialog } from "./asset-review-dialog";
import { DiscoverySyncBar } from "./discovery-sync-bar";
import { RegisterDeleteDialog } from "./register-delete-dialog";
import { RegisterLoadError } from "./register-load-error";

/** The values of the missing filter: the finds gone from their source, or the others. */
const MISSING_ONLY = "missing";
const STILL_SEEN = "seen";

/**
 * The assets in two tabs. The inventory is what the organization protects,
 * each asset with its owner role, confidentiality, integrity and
 * availability and the criticality derived from them. The finds tab holds
 * what discovery brought from Azure and GitHub, new ones first, with the
 * sync state of each source; there the rows are selected and reviewed in
 * bulk. The tab, search, filters, sort and page live in the URL and run on
 * the server. A row opens the asset's panel, read by id, so a link opens it
 * whatever page is shown. Members read; organization admins add, edit,
 * delete, review and sync.
 */
export function AssetRegister() {
  const t = useTranslations("compliance.assets");
  const { data: meResponse } = useGetMe();
  const me = meResponse?.data;
  const canManage = isOrganizationAdmin(me, me?.defaultOrganizationId);

  const [filters, setFilters] = useAssetFilterParams();
  const params = useMemo(() => toAssetListParams(filters), [filters]);
  const isFindsTab = filters.tab === AssetTab.new;
  const isNarrowed = Boolean(
    params.search ||
    params.category ||
    params.status ||
    params.source ||
    params.resourceType ||
    params.missing !== undefined ||
    (isFindsTab && filters.discoveryStatus)
  );
  const newFinds = useNewFindCount();
  const query = useAssets(params);
  const assets = useMemo((): AssetListResponse[] => query.data?.data ?? [], [query.data?.data]);
  const totalPages = query.data?.pagination?.totalPages ?? 0;
  const totalElements = query.data?.pagination?.totalElements ?? 0;
  const selectedQuery = useAssetDetail(filters.selected);
  const selectedAsset = selectedQuery.data?.data;
  const tRegister = useTranslations("compliance.register");

  // A link to an asset that is gone, or a read that failed, says so and
  // closes the panel instead of leaving the reader with nothing.
  const selectedError = selectedQuery.error;
  useEffect(() => {
    if (!selectedError) return;
    toast.error(
      assetErrorKey(selectedError) === "notFound"
        ? t("errors.notFound")
        : tRegister("detailLoadError")
    );
    void setFilters({ selected: null });
  }, [selectedError, t, tRegister, setFilters]);

  // A delete or a narrower filter elsewhere can leave the page in the URL
  // past the last one; the list then moves to the last page that exists.
  useEffect(() => {
    if (totalPages > 0 && filters.page > totalPages) {
      void setFilters({ page: totalPages });
    }
  }, [filters.page, totalPages, setFilters]);

  const [isDialogOpen, setIsDialogOpen] = useState(false);
  const [editing, setEditing] = useState<AssetListResponse | undefined>(undefined);
  const [isRetiring, setIsRetiring] = useState(false);
  const [deleting, setDeleting] = useState<AssetListResponse | undefined>(undefined);
  // Set when the server refused the delete because risks still hold the asset.
  const [blockingRiskKeys, setBlockingRiskKeys] = useState<string[] | null>(null);
  const deleteAsset = useDeleteAsset({ onRefusedForRisks: setBlockingRiskKeys });

  const handleAdd = useCallback(() => {
    setEditing(undefined);
    setIsRetiring(false);
    setIsDialogOpen(true);
  }, []);
  const handleEdit = useCallback((asset: AssetListResponse) => {
    setEditing(asset);
    setIsRetiring(false);
    setIsDialogOpen(true);
  }, []);
  const handleDelete = useCallback((asset: AssetListResponse) => {
    setBlockingRiskKeys(null);
    setDeleting(asset);
  }, []);
  const handleRetire = (asset: AssetListResponse) => {
    setDeleting(undefined);
    setBlockingRiskKeys(null);
    setEditing(asset);
    setIsRetiring(true);
    setIsDialogOpen(true);
  };
  const columns = useAssetColumns({
    tab: filters.tab,
    canManage,
    onEdit: handleEdit,
    onDelete: handleDelete,
  });

  // The finds tab holds discovered assets alone, which is where they are
  // reviewed. The selection belongs to the rows on screen, so another tab,
  // page, filter or sort starts it afresh.
  const isReviewable = canManage && isFindsTab;
  const [rowSelection, setRowSelection] = useState<RowSelectionState>({});
  const paramsKey = JSON.stringify(params);
  useEffect(() => {
    setRowSelection({});
  }, [paramsKey]);
  // Built from the rows as last fetched, so a review refused as stale is
  // sent again with the versions the refetch brought.
  const selectedFinds = useMemo(
    () => assets.filter((asset) => rowSelection[asset.id] && isDiscoveredAsset(asset)),
    [assets, rowSelection]
  );
  const [reviewStatus, setReviewStatus] = useState<AssetDiscoveryStatus | null>(null);

  const sorting = useMemo(
    (): SortingState => [{ id: filters.sortBy, desc: filters.sortDirection === "desc" }],
    [filters.sortBy, filters.sortDirection]
  );
  const handleSortingChange = useCallback(
    (next: SortingState) => {
      const parsed = AssetSortBySchema.safeParse(next[0]?.id);
      if (!next[0] || !parsed.success) {
        void setFilters({ sortBy: null, sortDirection: null, page: 1 });
        return;
      }
      void setFilters({
        sortBy: parsed.data,
        sortDirection: next[0].desc ? "desc" : "asc",
        page: 1,
      });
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
  // A find comes from a provider, never by hand.
  const sourceOptions = useMemo(
    (): SelectOption[] =>
      ASSET_SOURCES.filter((value) => !isFindsTab || value !== AssetSource.MANUAL).map((value) => ({
        value,
        label: t(`sources.${value}`),
      })),
    [t, isFindsTab]
  );
  const resourceTypeOptions = useMemo(
    (): SelectOption[] =>
      ASSET_RESOURCE_TYPES.map((value) => ({ value, label: t(`resourceTypes.${value}`) })),
    [t]
  );
  const discoveryStatusOptions = useMemo(
    (): SelectOption[] =>
      ASSET_DISCOVERY_STATUSES.map((value) => ({
        value,
        label: t(`discoveryStatuses.${value}`),
      })),
    [t]
  );
  const missingOptions = useMemo(
    (): SelectOption[] => [
      { value: MISSING_ONLY, label: t("filter.missingOnly") },
      { value: STILL_SEEN, label: t("filter.stillSeen") },
    ],
    [t]
  );

  // Bumped to empty the search box at once; its typed text is held inside it
  // until the debounce runs, so a cleared URL value alone would not reset it.
  const [searchResetSignal, setSearchResetSignal] = useState(0);
  const handleClearFilters = () => {
    setSearchResetSignal((current) => current + 1);
    void setFilters({
      search: null,
      category: null,
      status: null,
      source: null,
      discoveryStatus: null,
      resourceType: null,
      missing: null,
      page: 1,
    });
  };

  // Each tab starts unfiltered: the inventory by key, the finds latest first.
  const handleTabChange = (value: string) => {
    const parsed = AssetTabSchema.safeParse(value);
    if (!parsed.success || parsed.data === filters.tab) return;
    setSearchResetSignal((current) => current + 1);
    const isFinds = parsed.data === AssetTab.new;
    void setFilters({
      tab: parsed.data,
      search: null,
      category: null,
      status: null,
      source: null,
      discoveryStatus: null,
      resourceType: null,
      missing: null,
      sortBy: isFinds ? AssetSortBy.firstSeenAt : null,
      sortDirection: isFinds ? SortDirection.desc : null,
      page: 1,
    });
  };

  const pagination: SenseyTablePaginationConfig = {
    page: filters.page,
    pageSize: filters.amount,
    totalElements,
    totalPages,
    pageSizeOptions: ASSET_PAGE_SIZE_OPTIONS,
    onPageChange: (page) => void setFilters({ page }),
    onPageSizeChange: (amount) => void setFilters({ amount, page: 1 }),
  };

  const emptyMessage: ReactNode = (
    <div className="flex flex-col items-center gap-2 px-4 py-12 text-center">
      <span className="text-foreground text-sm font-semibold">
        {isNarrowed ? t("emptyFiltered") : isFindsTab ? t("emptyFinds") : t("empty")}
      </span>
      {!isNarrowed && (
        <span className="text-muted-foreground text-sm">
          {isFindsTab ? t("emptyFindsDescription") : t("emptyDescription")}
        </span>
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
        {canManage && !isFindsTab && (
          <Button size="sm" className="gap-1.5" onClick={handleAdd}>
            <Plus className="size-4" aria-hidden />
            {t("add")}
          </Button>
        )}
      </PageHeader>

      <Tabs value={filters.tab} onValueChange={handleTabChange}>
        <TabsList>
          {ASSET_TABS.map((tab) => (
            <TabsTrigger key={tab} value={tab} className="gap-1.5">
              {t(`tabs.${tab}`)}
              {tab === AssetTab.new && newFinds.count > 0 && (
                <span
                  className="kazan-grid-chip"
                  aria-label={t("tabs.newCount", { count: newFinds.count })}
                >
                  {newFinds.count}
                </span>
              )}
            </TabsTrigger>
          ))}
        </TabsList>
      </Tabs>

      <div className="flex w-full flex-wrap items-center gap-2">
        <SenseySearchInput
          value={filters.search}
          onSearchChange={(value) => void setFilters({ search: value ?? null, page: 1 })}
          placeholder={t("filter.search")}
          resetSignal={searchResetSignal}
          className="w-full sm:w-64"
        />
        {!isFindsTab && (
          <>
            <div className="w-full sm:w-52">
              <SelectFieldStandalone
                value={filters.category ?? ""}
                onValueChange={(value) => {
                  const parsed = AssetCategorySchema.safeParse(value);
                  void setFilters({ category: parsed.success ? parsed.data : null, page: 1 });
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
                  void setFilters({ status: parsed.success ? parsed.data : null, page: 1 });
                }}
                options={statusOptions}
                placeholder={t("filter.statusAll")}
                clearable
              />
            </div>
          </>
        )}
        <div className="w-full sm:w-40">
          <SelectFieldStandalone
            value={filters.source ?? ""}
            onValueChange={(value) => {
              const parsed = AssetSourceSchema.safeParse(value);
              void setFilters({ source: parsed.success ? parsed.data : null, page: 1 });
            }}
            options={sourceOptions}
            placeholder={t("filter.sourceAll")}
            clearable
          />
        </div>
        <div className="w-full sm:w-52">
          <SelectFieldStandalone
            value={filters.resourceType ?? ""}
            onValueChange={(value) => {
              const parsed = AssetResourceTypeSchema.safeParse(value);
              void setFilters({ resourceType: parsed.success ? parsed.data : null, page: 1 });
            }}
            options={resourceTypeOptions}
            placeholder={t("filter.resourceTypeAll")}
            clearable
          />
        </div>
        {isFindsTab && (
          <div className="w-full sm:w-44">
            <SelectFieldStandalone
              value={params.discoveryStatus ?? AssetDiscoveryStatus.NEW}
              onValueChange={(value) => {
                const parsed = AssetDiscoveryStatusSchema.safeParse(value);
                const status = parsed.success ? parsed.data : null;
                void setFilters({
                  discoveryStatus: status === AssetDiscoveryStatus.NEW ? null : status,
                  page: 1,
                });
              }}
              options={discoveryStatusOptions}
            />
          </div>
        )}
        {isFindsTab && (
          <div className="w-full sm:w-44">
            <SelectFieldStandalone
              value={filters.missing === null ? "" : filters.missing ? MISSING_ONLY : STILL_SEEN}
              onValueChange={(value) => {
                const missing = value === MISSING_ONLY ? true : value === STILL_SEEN ? false : null;
                void setFilters({ missing, page: 1 });
              }}
              options={missingOptions}
              placeholder={t("filter.missingAll")}
              clearable
            />
          </div>
        )}
      </div>

      {isFindsTab && <DiscoverySyncBar canManage={canManage} />}

      {isReviewable && (
        <div className="flex flex-wrap items-center gap-2" aria-live="polite">
          <span className="text-muted-foreground text-sm">
            {selectedFinds.length > 0
              ? t("review.selected", { count: selectedFinds.length })
              : t("review.selectHint")}
          </span>
          {ASSET_DISCOVERY_STATUSES.filter((status) => status !== params.discoveryStatus).map(
            (status) => (
              <Button
                key={status}
                size="sm"
                variant="outline"
                disabled={selectedFinds.length === 0}
                onClick={() => setReviewStatus(status)}
              >
                {t(`review.actions.${status}`)}
              </Button>
            )
          )}
        </div>
      )}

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
        <SenseyTable<AssetListResponse>
          columns={columns}
          data={assets}
          pagination={pagination}
          sorting={sorting}
          onSortingChange={handleSortingChange}
          isLoading={query.isPending}
          emptyMessage={emptyMessage}
          onRowClick={(asset) => void setFilters({ selected: asset.id })}
          rowClassName="cursor-pointer"
          enableSelection={isReviewable}
          rowSelection={rowSelection}
          onRowSelectionChange={setRowSelection}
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
          <AssetReviewDialog
            assets={selectedFinds}
            status={reviewStatus ?? AssetDiscoveryStatus.IN_SCOPE}
            open={reviewStatus !== null}
            onOpenChange={(open) => {
              if (!open) setReviewStatus(null);
            }}
            onReviewed={() => setRowSelection({})}
          />
          <AssetDialog
            asset={editing}
            retire={isRetiring}
            open={isDialogOpen}
            onOpenChange={setIsDialogOpen}
          />
          <RegisterDeleteDialog
            title={t("deleteTitle", { key: deleting ? assetLabel(deleting) : "" })}
            description={
              blockingRiskKeys
                ? t("errors.hasRisks", { keys: blockingRiskKeys.join(", ") })
                : t("deleteConfirm", {
                    key: deleting ? assetLabel(deleting) : "",
                    name: deleting?.name ?? "",
                  })
            }
            alternative={
              blockingRiskKeys && deleting
                ? { label: t("retire"), onSelect: () => handleRetire(deleting) }
                : undefined
            }
            open={!!deleting}
            isPending={deleteAsset.isPending}
            onOpenChange={(open) => {
              if (open) return;
              setDeleting(undefined);
              setBlockingRiskKeys(null);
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
