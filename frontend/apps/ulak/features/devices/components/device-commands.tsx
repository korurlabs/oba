"use client";

import { useCallback, useMemo, type ReactNode } from "react";
import { useTranslations } from "next-intl";
import { EmptyState } from "@oba/ui/sky/page-states";
import { TablePagination } from "@oba/ui/sky/table-pagination";
import { DataTable } from "@/components/data-table";
import { OrganizationLoadError } from "@/features/organizations/components/organization-load-error";
import { useDeviceCommands } from "../hooks/use-device";
import { useDeviceCommandColumns } from "../hooks/use-device-command-columns";
import { useDeviceCommandFilterParams } from "../hooks/use-device-command-filter-params";
import { toDeviceCommandQuery } from "../lib/device-command-filters";
import type { DeviceCommand, DeviceCommandSortBy } from "../schemas";

/**
 * A Mac's MDM commands, a page at a time, newest first unless the admin sorts
 * otherwise, with the sort and the page in the URL. Payloads and results are
 * never shown, as the API never returns them.
 */
export function DeviceCommands({
  organizationId,
  deviceId,
  action,
}: {
  organizationId: string;
  deviceId: string;
  /** Shown beside the title, such as the request for fresh inventory. */
  action?: ReactNode;
}) {
  const t = useTranslations("devices");
  const [filters, setFilters] = useDeviceCommandFilterParams();
  const query = useMemo(() => toDeviceCommandQuery(filters), [filters]);
  const {
    data: response,
    isLoading,
    isError,
    refetch,
  } = useDeviceCommands(organizationId, deviceId, query);

  const { sortBy, sortDirection } = filters;
  const handleSort = useCallback(
    (field: DeviceCommandSortBy) => {
      const nextDirection = field === sortBy && sortDirection === "asc" ? "desc" : "asc";
      void setFilters({ sortBy: field, sortDirection: nextDirection, page: 1 });
    },
    [sortBy, sortDirection, setFilters]
  );
  const columns = useDeviceCommandColumns({ sortBy, sortDirection, onSort: handleSort });
  const pagination = response?.pagination;

  return (
    <section className="flex flex-col gap-3" aria-labelledby="device-commands-title">
      <div className="flex items-center justify-between gap-2">
        <h2 id="device-commands-title" className="text-base font-medium">
          {t("commands.title")}
        </h2>
        {action}
      </div>
      {isError && !response ? (
        <OrganizationLoadError onRetry={() => void refetch()} />
      ) : (
        <DataTable<DeviceCommand>
          columns={columns}
          data={response?.data ?? []}
          isLoading={isLoading}
          loadingLabel={t("commands.loading")}
          getRowId={(command: DeviceCommand) => command.id}
          emptyMessage={
            <EmptyState
              title={t("commands.emptyTitle")}
              description={t("commands.emptyDescription")}
            />
          }
        />
      )}
      {pagination && pagination.totalPages > 1 && (
        <TablePagination
          page={pagination.currentPage}
          totalPages={pagination.totalPages}
          onPageChange={(page) => void setFilters({ page })}
          label={t("commands.pagination.label")}
          previousLabel={t("pagination.previous")}
          nextLabel={t("pagination.next")}
          summary={t("commands.pagination.summary", {
            page: pagination.currentPage,
            pages: pagination.totalPages,
            total: pagination.totalElements,
          })}
        />
      )}
    </section>
  );
}
