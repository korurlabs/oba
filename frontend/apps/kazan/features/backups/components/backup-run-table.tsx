"use client";

import { useCallback, useMemo, type ReactNode } from "react";
import type { SortingState } from "@tanstack/react-table";
import { SenseyTable, type SenseyTablePaginationConfig } from "@oba/shared/components/sensey-table";
import { useBackupRunColumns, type BackupRunColumnsVariant } from "../hooks/use-backup-run-columns";
import type {
  BackupRunListResponse,
  BackupSortDirection,
  BackupSourceListResponse,
} from "../schemas";

const NO_SOURCES: ReadonlyMap<string, BackupSourceListResponse> = new Map();

interface BackupRunTableProps {
  runs: BackupRunListResponse[];
  /**
   * `all` (the default) lists the runs of every source; `source` lists those
   * of one source, on that source's own page.
   */
  variant?: BackupRunColumnsVariant;
  /** The sources by id, for what each run backed up and where it went; read by `all` only. */
  sources?: ReadonlyMap<string, BackupSourceListResponse>;
  isLoading: boolean;
  pagination: SenseyTablePaginationConfig;
  sortBy: string;
  sortDirection: BackupSortDirection;
  /** A null column restores the default order, newest first. */
  onSortChange: (sortBy: string | null, sortDirection: BackupSortDirection | null) => void;
  emptyMessage: ReactNode;
}

/**
 * One page of backup runs with the pager below. The sort is the URL's and
 * runs on the server; the table only reflects it.
 */
export function BackupRunTable({
  runs,
  variant = "all",
  sources = NO_SOURCES,
  isLoading,
  pagination,
  sortBy,
  sortDirection,
  onSortChange,
  emptyMessage,
}: BackupRunTableProps) {
  const columns = useBackupRunColumns({ variant, sources });
  const sorting = useMemo(
    (): SortingState => [{ id: sortBy, desc: sortDirection === "desc" }],
    [sortBy, sortDirection]
  );
  const handleSortingChange = useCallback(
    (next: SortingState) => {
      const [first] = next;
      if (!first) {
        onSortChange(null, null);
        return;
      }
      onSortChange(first.id, first.desc ? "desc" : "asc");
    },
    [onSortChange]
  );

  return (
    <SenseyTable<BackupRunListResponse>
      columns={columns}
      data={runs}
      pagination={pagination}
      sorting={sorting}
      onSortingChange={handleSortingChange}
      isLoading={isLoading}
      emptyMessage={emptyMessage}
      virtualized={false}
      enableColumnResizing={false}
      getRowId={(row) => row.id}
    />
  );
}
