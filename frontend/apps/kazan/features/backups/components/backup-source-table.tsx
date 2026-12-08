"use client";

import { useCallback, useMemo, type ReactNode } from "react";
import type { SortingState } from "@tanstack/react-table";
import { SenseyTable } from "@oba/shared/components/sensey-table";
import { useBackupSourceColumns } from "../hooks/use-backup-source-columns";
import type { BackupSortDirection, BackupSourceListResponse } from "../schemas";

interface BackupSourceTableProps {
  sources: BackupSourceListResponse[];
  isLoading: boolean;
  /** True for an organization OWNER or ADMIN, the only roles the server lets check a source. */
  canManage: boolean;
  /** The sources whose check is running; their button spins and waits. */
  syncingIds: ReadonlySet<string>;
  /** The source the runs below are filtered to, highlighted. */
  selectedSourceId: string | null;
  sortBy: string;
  sortDirection: BackupSortDirection;
  /** A null column restores the default order, by name. */
  onSortChange: (sortBy: string | null, sortDirection: BackupSortDirection | null) => void;
  emptyMessage: ReactNode;
  onSync: (source: BackupSourceListResponse) => void;
}

/**
 * The organization's backup sources, a row each; a source's name opens its
 * own page. The source the runs below are filtered to is highlighted. The sort is the URL's and runs on the server;
 * the table only reflects it.
 */
export function BackupSourceTable({
  sources,
  isLoading,
  canManage,
  syncingIds,
  selectedSourceId,
  sortBy,
  sortDirection,
  onSortChange,
  emptyMessage,
  onSync,
}: BackupSourceTableProps) {
  const columns = useBackupSourceColumns({ canManage, syncingIds, onSync });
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
    <SenseyTable<BackupSourceListResponse>
      columns={columns}
      data={sources}
      sorting={sorting}
      onSortingChange={handleSortingChange}
      isLoading={isLoading}
      emptyMessage={emptyMessage}
      virtualized={false}
      enableColumnResizing={false}
      getRowId={(row) => row.id}
      rowClassName={(row) => (row.id === selectedSourceId ? "bg-primary/5" : "")}
    />
  );
}
