"use client";

import { ArrowDown, ArrowUp, ArrowUpDown } from "lucide-react";
import type { SortDirection } from "../schemas";

interface DeviceSortHeaderProps<TField extends string> {
  label: string;
  field: TField;
  sortBy: TField;
  sortDirection: SortDirection;
  /**
   * Names the column's sort state and what a click does, such as "Sort by
   * Model" or "Model, sorted ascending. Sort descending" on the sorted column.
   */
  sortLabel: string;
  onSort: (field: TField) => void;
}

/**
 * A column header that sorts a device table on the server, the list or a
 * Mac's command history. The arrow shows the
 * current direction on the sorted column; the others show a neutral arrow.
 */
export function DeviceSortHeader<TField extends string>({
  label,
  field,
  sortBy,
  sortDirection,
  sortLabel,
  onSort,
}: DeviceSortHeaderProps<TField>) {
  const isSorted = sortBy === field;
  const Icon = !isSorted ? ArrowUpDown : sortDirection === "asc" ? ArrowUp : ArrowDown;

  return (
    <button
      type="button"
      onClick={() => onSort(field)}
      aria-label={sortLabel}
      aria-pressed={isSorted}
      className="hover:text-foreground inline-flex items-center gap-1"
    >
      {label}
      <Icon
        className={isSorted ? "size-3.5" : "text-muted-foreground/60 size-3.5"}
        aria-hidden="true"
      />
    </button>
  );
}
