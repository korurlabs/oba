import { describe, expect, test } from "bun:test";
import { renderToStaticMarkup } from "react-dom/server";
import type { ColumnDef } from "@tanstack/react-table";
import { DataTable } from "./data-table";

type Item = { id: string; name: string };

const NAME: ColumnDef<Item, unknown> = { id: "name", header: "Name", meta: { flex: true } };

function render(columns: ColumnDef<Item, unknown>[]): string {
  return renderToStaticMarkup(
    <DataTable
      columns={columns}
      data={[{ id: "1", name: "One" }]}
      getRowId={(item) => item.id}
      label="Items"
    />
  );
}

describe("DataTable", () => {
  test("keeps room for the free column beside the fixed ones on a narrow screen", () => {
    expect(render([NAME, { id: "date", header: "Date", size: 130 }])).toContain("min-width:330px");
  });

  test("leaves the width to the browser when no column names one", () => {
    expect(render([NAME])).not.toContain("min-width");
  });
});
