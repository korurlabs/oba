"use client";

import { useMemo } from "react";
import type { ColumnToggleItem } from "@oba/shared/components/sensey-table";
import { useTicketColumns } from "./use-ticket-columns";

/**
 * The entries of the Columns tab for a ticket table, one per ticket column.
 *
 * Every ticket table offers the same list, so a layout saved on one table (or
 * saved as the default) names the same column ids on every other table. The
 * drill register adds its Drill type column and the Expirations page its
 * Expiration type and Expires columns, which no other table has.
 */
export function useTicketColumnToggleItems(options?: {
  /** The disaster drill register also offers its Drill type column. */
  showDrillType?: boolean;
  /** The Expirations page also offers its Expiration type and Expires columns. */
  showExpiration?: boolean;
}): ColumnToggleItem[] {
  const columns = useTicketColumns({
    showDrillType: options?.showDrillType,
    showExpiration: options?.showExpiration,
  });
  return useMemo<ColumnToggleItem[]>(
    () =>
      columns.map((col) => {
        const id =
          (col as { accessorKey?: string }).accessorKey?.toString() ??
          (col as { id?: string }).id ??
          "";
        return {
          id,
          header: typeof col.header === "string" ? col.header : id,
          canHide: col.enableHiding !== false,
        };
      }),
    [columns],
  );
}
