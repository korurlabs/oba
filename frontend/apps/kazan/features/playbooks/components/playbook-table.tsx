"use client";

import { useCallback, useMemo, type ReactNode } from "react";
import type { SortingState } from "@tanstack/react-table";
import { SenseyTable } from "@oba/shared/components/sensey-table";
import { usePlaybookColumns } from "../hooks/use-playbook-columns";
import type { PlaybookListItem } from "../schemas";

interface PlaybookTableProps {
  playbooks: PlaybookListItem[];
  isLoading: boolean;
  sortBy: string;
  sortDirection: "asc" | "desc";
  /** A null column restores the default order, by key. */
  onSortChange: (sortBy: string | null, sortDirection: "asc" | "desc" | null) => void;
  emptyMessage: ReactNode;
}

/**
 * Every playbook of the organization, a row each. The server sends them all
 * in one answer, so the table has no pager. The sort is the URL's and runs on
 * the server; the table only reflects it.
 */
export function PlaybookTable({
  playbooks,
  isLoading,
  sortBy,
  sortDirection,
  onSortChange,
  emptyMessage,
}: PlaybookTableProps) {
  const columns = usePlaybookColumns();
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
    <SenseyTable<PlaybookListItem>
      columns={columns}
      data={playbooks}
      sorting={sorting}
      onSortingChange={handleSortingChange}
      isLoading={isLoading}
      emptyMessage={emptyMessage}
      getRowId={(row) => row.id}
    />
  );
}
