"use client";

import { useCallback, useMemo, type ReactNode } from "react";
import type { SortingState } from "@tanstack/react-table";
import { SenseyTable } from "@oba/shared/components/sensey-table";
import { useBackupSourceColumns } from "../hooks/use-backup-source-columns";
import type { BackupSortDirection, BackupSource } from "../schemas";

interface BackupSourceTableProps {
  sources: BackupSource[];
  isLoading: boolean;
  /** True for an organization OWNER or ADMIN, the only roles the server lets sync and delete. */
  canManage: boolean;
  /** The sources whose sync is running; their sync button spins and waits. */
  syncingIds: ReadonlySet<string>;
  /** The source the runs below are filtered to, highlighted. */
  selectedSourceId: string | null;
  sortBy: string;
  sortDirection: BackupSortDirection;
  /** A null column restores the default order, by name. */
  onSortChange: (sortBy: string | null, sortDirection: BackupSortDirection | null) => void;
  emptyMessage: ReactNode;
  onSelect: (source: BackupSource) => void;
  onSync: (source: BackupSource) => void;
  onDelete: (source: BackupSource) => void;
}

/**
 * The organization's backup sources, a row each. Clicking a row filters the
 * runs below to that source. The sort is the URL's and runs on the server;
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
  onSelect,
  onSync,
  onDelete,
}: BackupSourceTableProps) {
  const columns = useBackupSourceColumns({ canManage, syncingIds, onSync, onDelete });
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
    <SenseyTable<BackupSource>
      columns={columns}
      data={sources}
      sorting={sorting}
      onSortingChange={handleSortingChange}
      isLoading={isLoading}
      emptyMessage={emptyMessage}
      virtualized={false}
      enableColumnResizing={false}
      getRowId={(row) => row.id}
      onRowClick={onSelect}
      rowClassName={(row) =>
        row.id === selectedSourceId ? "bg-primary/5 cursor-pointer" : "cursor-pointer"
      }
    />
  );
}
