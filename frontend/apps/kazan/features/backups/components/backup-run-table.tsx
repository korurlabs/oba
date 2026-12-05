"use client";

import { useCallback, useMemo, type ReactNode } from "react";
import type { SortingState } from "@tanstack/react-table";
import { SenseyTable, type SenseyTablePaginationConfig } from "@oba/shared/components/sensey-table";
import { useBackupRunColumns } from "../hooks/use-backup-run-columns";
import type { BackupRun, BackupSortDirection } from "../schemas";

interface BackupRunTableProps {
  runs: BackupRun[];
  /** Source names by id, for the source column. */
  sourceNames: ReadonlyMap<string, string>;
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
  sourceNames,
  isLoading,
  pagination,
  sortBy,
  sortDirection,
  onSortChange,
  emptyMessage,
}: BackupRunTableProps) {
  const columns = useBackupRunColumns({ sourceNames });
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
    <SenseyTable<BackupRun>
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
