import { useMemo } from "react";
import type { ColumnDef } from "@tanstack/react-table";
import type { TicketListResponse } from "@/features/tickets/schemas";
import { useTicketColumns } from "@/features/tickets/hooks/use-ticket-columns";
import type { ColumnLayout } from "@/hooks/use-board-preferences";

/**
 * What a picker shows until the reader saves a layout for it: the columns
 * that identify a ticket and say where it is planned, its priority and
 * mission rank, and the progress in percent a daily update line starts
 * from. Every other column can be turned on in the Columns tab. A
 * constant, as `useBoardPreferences` requires.
 */
export const TICKET_PICKER_COLUMN_LAYOUT: ColumnLayout = {
  columnVisibility: {
    type: false,
    project: false,
    labels: false,
    reviewer: false,
    dueDate: false,
    createdAt: false,
  },
  columnOrder: [
    "key",
    "title",
    "board",
    "sprint",
    "backlog",
    "status",
    "priority",
    "missionRank",
    "assignee",
    "progress",
  ],
};

function columnId(column: ColumnDef<TicketListResponse, unknown>): string {
  return (
    (column as { accessorKey?: string }).accessorKey?.toString() ??
    (column as { id?: string }).id ??
    ""
  );
}

/**
 * Columns of a ticket picker: the columns of every ticket table, the title
 * taking the free width. Which of them show, and in what order, is the
 * reader's layout for that picker.
 */
export const useTicketPickerColumns = () => {
  const ticketColumns = useTicketColumns();

  return useMemo<ColumnDef<TicketListResponse, unknown>[]>(
    () =>
      ticketColumns.map((column) => {
        const id = columnId(column);
        if (id === "title") return { ...column, meta: { ...column.meta, flex: true } };
        if (id === "board") return { ...column, meta: undefined };
        return column;
      }),
    [ticketColumns],
  );
};
