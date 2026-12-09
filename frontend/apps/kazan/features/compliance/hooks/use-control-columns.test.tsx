import { describe, expect, test } from "bun:test";
import type { ReactNode } from "react";
import { renderToStaticMarkup } from "react-dom/server";
import { NextIntlClientProvider } from "next-intl";
import {
  createTable,
  getCoreRowModel,
  getSortedRowModel,
  type ColumnDef,
  type SortingState,
} from "@tanstack/react-table";
import en from "@/locales/en.json";
import type { ControlListResponse } from "../schemas";
import { useControlColumns, type ControlTableRow } from "./use-control-columns";

function makeControl(number: number, name: string): ControlListResponse {
  return {
    id: `c${number}`,
    key: `KCTL-${String(number).padStart(2, "0")}`,
    number,
    name,
    description: null,
    expected: `${name} holds`,
    weight: 10,
    category: "DATA",
    outcome: "TODO",
    status: "NOT_STARTED",
    updatedAt: new Date("2026-11-25T08:30:00Z"),
  } as unknown as ControlListResponse;
}

function wrap(children: ReactNode) {
  return (
    <NextIntlClientProvider locale="en" messages={en} timeZone="UTC">
      {children}
    </NextIntlClientProvider>
  );
}

/** Reads the columns the hook builds. */
function columnsFor(canManage: boolean): ColumnDef<ControlTableRow, unknown>[] {
  let captured: ColumnDef<ControlTableRow, unknown>[] = [];
  function Probe() {
    captured = useControlColumns({
      canManage,
      onEdit: () => undefined,
      onDelete: () => undefined,
      onOutcomeChange: () => undefined,
      onStatusChange: () => undefined,
      savingControlIds: new Set(),
    });
    return null;
  }
  renderToStaticMarkup(wrap(<Probe />));
  return captured;
}

function cellMarkup(id: string, control: ControlListResponse): string {
  const column = columnsFor(false).find((candidate) => candidate.id === id);
  if (!column || typeof column.cell !== "function") throw new Error(`no cell for ${id}`);
  const render = column.cell as (context: unknown) => ReactNode;
  function Cell() {
    return <>{render({ row: { original: control } })}</>;
  }
  return renderToStaticMarkup(wrap(<Cell />));
}

/** The keys of `data` in the order a sort on one column puts them. */
function sortedKeys(data: ControlListResponse[], sorting: SortingState): string[] {
  const table = createTable<ControlTableRow>({
    data,
    columns: columnsFor(false),
    state: { sorting, columnPinning: {}, columnVisibility: {} },
    onStateChange: () => undefined,
    renderFallbackValue: null,
    getCoreRowModel: getCoreRowModel(),
    getSortedRowModel: getSortedRowModel(),
  });
  return table.getSortedRowModel().rows.map((row) => row.original.key);
}

describe("useControlColumns", () => {
  test("the key column comes first, before the name", () => {
    expect(columnsFor(true).map((column) => column.id)).toEqual([
      "key",
      "name",
      "category",
      "requirements",
      "weight",
      "outcome",
      "status",
      "updatedAt",
      "actions",
    ]);
  });

  test("a reader who is not an admin gets a view button instead of edit and delete", () => {
    const control = makeControl(23, "No immutable backup");
    const markup = cellMarkup("actions", control);
    expect(markup).toContain('aria-label="View control: No immutable backup"');
    expect(markup).not.toContain('aria-label="Edit control');
    expect(markup).not.toContain('aria-label="Delete');
  });

  test("the key and the name link to the control's page; the name cell holds the plain name", () => {
    const control = makeControl(23, "No immutable backup");
    expect(cellMarkup("key", control)).toContain(">KCTL-23</a>");
    expect(cellMarkup("key", control)).toContain("/compliance/controls/KCTL-23");
    expect(cellMarkup("name", control)).toContain(">No immutable backup</a>");
    expect(cellMarkup("name", control)).not.toContain(">KCTL-23<");
  });

  test("the key column sorts by number, not by text", () => {
    const data = [makeControl(10, "Ten"), makeControl(9, "Nine"), makeControl(100, "Hundred")];
    expect(sortedKeys(data, [])).toEqual(["KCTL-10", "KCTL-09", "KCTL-100"]);
    expect(sortedKeys(data, [{ id: "key", desc: false }])).toEqual([
      "KCTL-09",
      "KCTL-10",
      "KCTL-100",
    ]);
    expect(sortedKeys(data, [{ id: "key", desc: true }])).toEqual([
      "KCTL-100",
      "KCTL-10",
      "KCTL-09",
    ]);
  });
});
