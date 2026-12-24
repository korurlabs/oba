"use client";

import { useCallback, useMemo } from "react";
import { useTranslations } from "next-intl";
import { FilterPopover, type FilterCategory } from "@oba/ui/sky/filter-popover";
import { ListToolbar } from "@oba/ui/sky/list-toolbar";
import { ListEmptyState } from "@oba/ui/sky/page-states";
import { SearchInput } from "@oba/ui/sky/search-input";
import { TablePagination } from "@oba/ui/sky/table-pagination";
import { DataTable } from "@/components/data-table";
import {
  useClearSearchLabel,
  useFilterPopoverLabels,
  useListEmptyLabels,
} from "@/components/list-labels";
import { OrganizationLoadError } from "@/features/organizations/components/organization-load-error";
import { useOrganizationMembers } from "@/features/organizations/hooks/use-organization-members";
import { useDeviceCompliance } from "../hooks/use-device-findings";
import { useDevices } from "../hooks/use-devices";
import { AppleCredentialBanner } from "./apple-credential-banner";
import { useDeviceColumns } from "../hooks/use-device-columns";
import { useDeviceFilterParams } from "../hooks/use-device-filter-params";
import {
  CLEARED_DEVICE_FILTERS,
  CLEARED_DEVICE_POPOVER_FILTERS,
  hasActiveDeviceFilter,
  toDeviceQuery,
} from "../lib/device-filters";
import { DeviceStatusSchema, type DeviceListItem, type DeviceSortBy } from "../schemas";

/**
 * The organization's Macs, a page at a time, with the search, the status and
 * owner filters, the sort and the page in the URL. Paging, sorting and
 * filtering run on the server, so the list scales with the fleet. The
 * compliance of the page's Macs arrives in one request for the page.
 */
export function DevicesTab({ organizationId }: { organizationId: string }) {
  const t = useTranslations("devices");
  const [filters, setFilters] = useDeviceFilterParams();
  const filterLabels = useFilterPopoverLabels();
  const clearSearchLabel = useClearSearchLabel();
  const emptyLabels = useListEmptyLabels({
    emptyTitle: t("emptyTitle"),
    emptyDescription: t("emptyDescription"),
    filteredTitle: t("filteredTitle"),
  });

  const query = useMemo(() => toDeviceQuery(filters), [filters]);
  const { data: response, isLoading, isError, refetch } = useDevices(organizationId, query);
  const { data: membersResponse, isError: isMembersError } = useOrganizationMembers(organizationId);

  // A stable handler keeps the column memo, so the cells do not remount.
  const { sortBy, sortDirection } = filters;
  const handleSort = useCallback(
    (field: DeviceSortBy) => {
      const nextDirection = field === sortBy && sortDirection === "asc" ? "desc" : "asc";
      void setFilters({ sortBy: field, sortDirection: nextDirection, page: 1 });
    },
    [sortBy, sortDirection, setFilters]
  );

  // One compliance request for the Macs the page shows, not one per row.
  const deviceIds = useMemo(
    () => (response?.data ?? []).map((device) => device.id),
    [response?.data]
  );
  const complianceQuery = useDeviceCompliance(organizationId, deviceIds);
  const compliance = useMemo(
    () => ({
      byDevice: complianceQuery.data,
      isLoading: complianceQuery.isLoading,
      isError: complianceQuery.isError,
    }),
    [complianceQuery.data, complianceQuery.isLoading, complianceQuery.isError]
  );
  const columns = useDeviceColumns({ sortBy, sortDirection, onSort: handleSort, compliance });

  const ownerOptions = useMemo(
    () =>
      (membersResponse?.data ?? []).map((member) => ({
        value: member.userId,
        label: `${member.firstName} ${member.lastName}`.trim() || member.email,
      })),
    [membersResponse?.data]
  );

  const filterCategories: FilterCategory[] = [
    {
      key: "status",
      label: t("columns.status"),
      mode: "single",
      value: filters.status,
      onChange: (value) => {
        const status = DeviceStatusSchema.safeParse(value);
        void setFilters({ status: status.success ? status.data : null, page: 1 });
      },
      options: DeviceStatusSchema.options.map((value) => ({
        value,
        label: t(`statuses.${value}`),
      })),
    },
    {
      key: "owner",
      label: t("columns.owner"),
      mode: "single",
      searchable: true,
      value: filters.owner,
      onChange: (value) => void setFilters({ owner: value, page: 1 }),
      options: ownerOptions,
      // Without the members the owner filter has no options; it says why
      // instead of looking like an organization without members.
      error: isMembersError && !membersResponse ? t("ownersLoadError") : null,
    },
  ];

  const devices = response?.data ?? [];
  const pagination = response?.pagination;

  return (
    <div className="flex flex-col gap-4">
      <AppleCredentialBanner organizationId={organizationId} />

      <ListToolbar
        search={
          <SearchInput
            value={filters.search}
            onSearchChange={(search) => void setFilters({ search: search ?? null, page: 1 })}
            label={t("searchLabel")}
            clearLabel={clearSearchLabel}
          />
        }
        filters={
          <FilterPopover
            categories={filterCategories}
            onClear={() => void setFilters(CLEARED_DEVICE_POPOVER_FILTERS)}
            labels={filterLabels}
          />
        }
      />

      {isError && !response ? (
        <OrganizationLoadError onRetry={() => void refetch()} />
      ) : (
        <DataTable<DeviceListItem>
          columns={columns}
          data={devices}
          isLoading={isLoading}
          loadingLabel={t("loading")}
          getRowId={(device: DeviceListItem) => device.id}
          emptyMessage={
            <ListEmptyState
              filtered={hasActiveDeviceFilter(filters)}
              onClearFilters={() => void setFilters(CLEARED_DEVICE_FILTERS)}
              labels={emptyLabels}
            />
          }
        />
      )}

      {pagination && pagination.totalPages > 1 && (
        <TablePagination
          page={pagination.currentPage}
          totalPages={pagination.totalPages}
          onPageChange={(page) => void setFilters({ page })}
          label={t("pagination.label")}
          previousLabel={t("pagination.previous")}
          nextLabel={t("pagination.next")}
          summary={t("pagination.summary", {
            page: pagination.currentPage,
            pages: pagination.totalPages,
            total: pagination.totalElements,
          })}
        />
      )}
    </div>
  );
}
