"use client";

import { useCallback, useMemo, type ReactNode } from "react";
import type { SortingState } from "@tanstack/react-table";
import { SenseyTable } from "@oba/shared/components/sensey-table";
import { useRunbookColumns } from "../hooks/use-runbook-columns";
import type { RunbookListItem } from "../schemas";

interface RunbookTableProps {
  runbooks: RunbookListItem[];
  isLoading: boolean;
  sortBy: string;
  sortDirection: "asc" | "desc";
  /** A null column restores the default order, by key. */
  onSortChange: (sortBy: string | null, sortDirection: "asc" | "desc" | null) => void;
  emptyMessage: ReactNode;
}

/**
 * Every runbook of the organization, a row each. The server sends them all
 * in one answer, so the table has no pager. The sort is the URL's and runs on
 * the server; the table only reflects it.
 */
export function RunbookTable({
  runbooks,
  isLoading,
  sortBy,
  sortDirection,
  onSortChange,
  emptyMessage,
}: RunbookTableProps) {
  const columns = useRunbookColumns();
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
    <SenseyTable<RunbookListItem>
      columns={columns}
      data={runbooks}
      sorting={sorting}
      onSortingChange={handleSortingChange}
      isLoading={isLoading}
      emptyMessage={emptyMessage}
      getRowId={(row) => row.id}
    />
  );
}
