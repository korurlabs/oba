"use client";

import { Fragment, type ComponentProps, type ReactNode } from "react";
import {
  flexRender,
  getCoreRowModel,
  useReactTable,
  type Cell,
  type Column,
  type ColumnDef,
  type Header,
  type Row,
} from "@tanstack/react-table";
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from "@oba/ui/sky/table";
import { groupRuns } from "@/lib/group-runs";
import { cn } from "@/lib/utils";

/**
 * What a column may say about its layout: `flex` takes the free width, the
 * others keep the width their `size` gives, and `align` sets the text side,
 * such as right for money. A column with `showFrom` makes way for the others
 * while the list is narrower than that.
 */
export type DataTableColumnMeta = {
  flex?: boolean;
  align?: "left" | "center" | "right";
  showFrom?: "wide" | "widest";
};

function columnMeta(meta: unknown): DataTableColumnMeta {
  return (meta as DataTableColumnMeta | undefined) ?? {};
}

const ALIGN_CLASS: Record<NonNullable<DataTableColumnMeta["align"]>, string> = {
  left: "text-left",
  center: "text-center",
  right: "text-right",
};

const SHOW_FROM_CLASS: Record<NonNullable<DataTableColumnMeta["showFrom"]>, string> = {
  wide: "hidden @2xl:table-cell",
  widest: "hidden @3xl:table-cell",
};

/** The classes of a header or body cell that follow from its column. */
function columnClass(meta: unknown): string {
  const { align = "left", showFrom } = columnMeta(meta);
  return cn(ALIGN_CLASS[align], showFrom && SHOW_FROM_CLASS[showFrom]);
}

/** Whether a column keeps the width its `size` gives, rather than sharing the free width. */
function hasFixedWidth<T>(column: Column<T, unknown>): boolean {
  return !columnMeta(column.columnDef.meta).flex && column.columnDef.size !== undefined;
}

/** A column's width: fixed from its `size`, unless it takes the free width or names none. */
function widthStyle<T>(column: Column<T, unknown>): { width?: number } {
  return hasFixedWidth(column) ? { width: column.getSize() } : {};
}

/**
 * The least width a column without a fixed width keeps, so the name column
 * stays readable beside wide fixed columns.
 */
const FREE_COLUMN_MIN_WIDTH = 200;

/**
 * The narrowest the table may get. A fixed layout gives the free columns only
 * what the fixed ones leave, which is nothing once they fill the panel; with
 * this floor the panel scrolls sideways instead of collapsing those columns.
 * A column that hides on a narrow list never makes that list scroll.
 */
function tableMinWidth<T>(columns: Column<T, unknown>[]): number {
  let width = 0;
  for (const column of columns) {
    if (columnMeta(column.columnDef.meta).showFrom) continue;
    width += hasFixedWidth(column) ? column.getSize() : FREE_COLUMN_MIN_WIDTH;
  }
  return width;
}

interface DataTableProps<T> {
  columns: ColumnDef<T, unknown>[];
  data: readonly T[];
  getRowId: (row: T) => string;
  /** Opens a row; the row's own link stays the way for the keyboard. */
  onRowClick?: (row: T) => void;
  /** Names the table for assistive technology. */
  label: string;
  /** Names the group a row belongs to; a heading stands where the name changes. */
  groupLabel?: (row: T) => string;
  /** Marks the rows as stale while a newer page loads. */
  isFetching?: boolean;
  /**
   * Draws a body row in place of the plain one, such as a row that can be
   * dragged. It renders a `TableRow` with the props it gets, which hold the
   * cells, the click and the classes.
   */
  renderRow?: (row: T, props: ComponentProps<typeof TableRow>) => ReactNode;
}

/**
 * A list as Drive shows one: a white bordered panel with a tinted header and
 * low rows. The caller renders the loading, error and empty states in its place.
 */
export function DataTable<T>({
  columns,
  data,
  getRowId,
  onRowClick,
  label,
  groupLabel,
  isFetching = false,
  renderRow = (_row, props) => <TableRow {...props} />,
}: DataTableProps<T>) {
  const table = useReactTable<T>({
    columns,
    // The table only reads its rows.
    data: data as T[],
    getRowId: (row: T) => getRowId(row),
    getCoreRowModel: getCoreRowModel(),
    // TanStack fills a `size` of 150 into every column that names none, which
    // would give such a column a fixed width; clearing the default keeps
    // `columnDef.size` to what the caller wrote.
    defaultColumn: { size: undefined },
  });
  // Fixed widths hold only when a column names one; otherwise the browser sizes them to the text.
  const fixedLayout = columns.some((column: ColumnDef<T, unknown>) => column.size !== undefined);
  const groups = groupRuns(table.getRowModel().rows, (row) => groupLabel?.(row.original) ?? "");

  return (
    <div className="bg-card @container overflow-hidden rounded-lg border">
      <Table
        aria-label={label}
        aria-busy={isFetching}
        className={cn("text-[13px]", fixedLayout && "table-fixed")}
        style={fixedLayout ? { minWidth: tableMinWidth(table.getVisibleLeafColumns()) } : undefined}
      >
        <TableHeader className="bg-band">
          {table.getHeaderGroups().map((group) => (
            <TableRow key={group.id} className="hover:bg-transparent">
              {group.headers.map((header: Header<T, unknown>) => (
                <TableHead
                  key={header.id}
                  scope="col"
                  style={widthStyle(header.column)}
                  className={cn(
                    "text-muted-foreground h-[34px] px-1.5 text-[12.5px] first:pl-3.5",
                    columnClass(header.column.columnDef.meta)
                  )}
                >
                  {header.isPlaceholder
                    ? null
                    : flexRender(header.column.columnDef.header, header.getContext())}
                </TableHead>
              ))}
            </TableRow>
          ))}
        </TableHeader>
        <TableBody className={cn(isFetching && "opacity-60")}>
          {groups.map((group) => (
            // By its name, as a new first row would mount the whole group anew and close an open menu.
            <Fragment key={group.label}>
              {group.label !== "" && (
                <TableRow className="hover:bg-transparent">
                  <TableHead
                    scope="rowgroup"
                    // No column span: a span would hold open the columns a narrow list hides.
                    className="text-body h-[29px] px-3.5 text-[12.5px] font-semibold"
                  >
                    {group.label}
                  </TableHead>
                </TableRow>
              )}
              {group.items.map((row: Row<T>) => (
                <Fragment key={row.id}>
                  {renderRow(row.original, {
                    onClick: onRowClick ? () => onRowClick(row.original) : undefined,
                    className: cn(
                      "hover:bg-band border-separator border-dashed",
                      onRowClick && "cursor-pointer"
                    ),
                    children: row.getVisibleCells().map((cell: Cell<T, unknown>) => (
                      <TableCell
                        key={cell.id}
                        className={cn(
                          "h-[38px] px-1.5 py-1 wrap-anywhere first:pl-3.5",
                          columnClass(cell.column.columnDef.meta)
                        )}
                      >
                        {flexRender(cell.column.columnDef.cell, cell.getContext())}
                      </TableCell>
                    )),
                  })}
                </Fragment>
              ))}
            </Fragment>
          ))}
        </TableBody>
      </Table>
    </div>
  );
}
