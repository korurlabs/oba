import { describe, expect, test } from "bun:test";
import type { ColumnDef } from "@tanstack/react-table";
import { renderToStaticMarkup } from "react-dom/server";

import { DataTable } from "./data-table";

type Item = { id: string; name: string; amount: number };

const DATA: Item[] = [{ id: "1", name: "Invoice", amount: 12 }];

function markup(columns: ColumnDef<Item, unknown>[]): string {
  return renderToStaticMarkup(
    <DataTable columns={columns} data={DATA} getRowId={(row: Item) => row.id} label="Items" />
  );
}

/** The header cells' opening tags, in column order. */
function headerTags(html: string): string[] {
  return html.match(/<th\s[^>]*>/g) ?? [];
}

describe("DataTable", () => {
  test("gives a fixed width only to the column that names a size", () => {
    const html = markup([
      { id: "name", header: "Name", cell: ({ row }) => row.original.name },
      { id: "amount", header: "Amount", size: 120, cell: ({ row }) => row.original.amount },
    ]);
    const [name, amount] = headerTags(html);
    expect(name).not.toContain("width");
    expect(amount).toContain("width:120px");
    // The column without a size counts with the free-column floor, not a default size.
    expect(html).toContain("min-width:320px");
    expect(html).toContain("table-fixed");
  });

  test("leaves every width to the browser when no column names a size", () => {
    const html = markup([
      { id: "name", header: "Name", cell: ({ row }) => row.original.name },
      { id: "amount", header: "Amount", cell: ({ row }) => row.original.amount },
    ]);
    for (const tag of headerTags(html)) {
      expect(tag).not.toContain("width");
    }
    expect(html).not.toContain("min-width");
    expect(html).not.toContain("table-fixed");
  });

  test("a column that hides on a narrow list does not make that list scroll", () => {
    const html = markup([
      { id: "name", header: "Name", cell: ({ row }) => row.original.name },
      {
        id: "amount",
        header: "Amount",
        size: 120,
        cell: ({ row }) => row.original.amount,
        meta: { showFrom: "wide" },
      },
    ]);
    expect(headerTags(html)[1]).toContain("hidden @2xl:table-cell");
    expect(html).toContain("min-width:200px");
  });

  test("a heading stands above each run of rows with the same group", () => {
    const html = renderToStaticMarkup(
      <DataTable
        columns={[{ id: "name", header: "Name", cell: ({ row }) => row.original.name }]}
        data={["a", "b", "c"].map((name, amount) => ({ id: name, name, amount }))}
        getRowId={(row: Item) => row.id}
        groupLabel={(row) => (row.amount < 2 ? "Low" : "High")}
        label="Items"
      />
    );
    const cells = [...html.matchAll(/<t[hd](?: [^>]*)?>([^<]*)</g)].map((match) => match[1]);
    expect(cells).toEqual(["Name", "Low", "a", "b", "High", "c"]);
  });
});
