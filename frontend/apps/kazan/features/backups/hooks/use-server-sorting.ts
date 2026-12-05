"use client";

import { useCallback, useMemo } from "react";
import type { SortingState } from "@tanstack/react-table";
import type { BackupSortDirection } from "../schemas";

/** A null column restores the list's default order. */
export type BackupSortChangeHandler = (
  sortBy: string | null,
  sortDirection: BackupSortDirection | null
) => void;

/**
 * The table sorting of a sort the server runs: the table shows the page's
 * `sortBy` and `sortDirection` and hands a header click back to the page,
 * which asks the server for the new order.
 */
export function useServerSorting(
  sortBy: string,
  sortDirection: BackupSortDirection,
  onSortChange: BackupSortChangeHandler
) {
  const sorting = useMemo(
    (): SortingState => [{ id: sortBy, desc: sortDirection === "desc" }],
    [sortBy, sortDirection]
  );
  const onSortingChange = useCallback(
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
  return { sorting, onSortingChange };
}
