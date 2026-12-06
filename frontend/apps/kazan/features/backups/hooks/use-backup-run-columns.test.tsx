import { describe, expect, test } from "bun:test";
import type { ReactNode } from "react";
import { renderToStaticMarkup } from "react-dom/server";
import { NextIntlClientProvider } from "next-intl";
import type { ColumnDef } from "@tanstack/react-table";
import en from "@/locales/en.json";
import type { BackupRun } from "../schemas";
import { useBackupRunColumns } from "./use-backup-run-columns";

const t = en.backupRuns;

const run: BackupRun = {
  id: "r1",
  sourceId: "s1",
  externalName: "backup_20261205T060000",
  kind: "ON_DEMAND",
  completedAt: "2026-12-05T06:00:00Z",
  syncedAt: "2026-12-05T09:00:00Z",
};

function wrap(children: ReactNode) {
  return (
    <NextIntlClientProvider locale="en" messages={en} timeZone="UTC">
      {children}
    </NextIntlClientProvider>
  );
}

/** Reads the columns the hook builds, then renders one cell of one column. */
function columnsFor(sourceNames: ReadonlyMap<string, string>): ColumnDef<BackupRun, unknown>[] {
  let captured: ColumnDef<BackupRun, unknown>[] = [];
  function Probe() {
    captured = useBackupRunColumns({ sourceNames });
    return null;
  }
  renderToStaticMarkup(wrap(<Probe />));
  return captured;
}

function cellMarkup(columns: ColumnDef<BackupRun, unknown>[], id: string): string {
  const column = columns.find((candidate) => candidate.id === id);
  if (!column || typeof column.cell !== "function") throw new Error(`no cell for ${id}`);
  const render = column.cell as (context: unknown) => ReactNode;
  function Cell() {
    return <>{render({ row: { original: run } })}</>;
  }
  return renderToStaticMarkup(wrap(<Cell />));
}

const names = new Map([["s1", "Production database"]]);

describe("useBackupRunColumns", () => {
  test("column ids are the server sortBy values, with the source in between", () => {
    expect(columnsFor(names).map((column) => column.id)).toEqual([
      "completedAt",
      "source",
      "kind",
      "externalName",
    ]);
  });

  test("only the source column cannot be sorted", () => {
    for (const column of columnsFor(names)) {
      expect(column.enableSorting !== false).toBe(column.id !== "source");
    }
  });

  test("the cells show the time, the source name, the kind and the backup name", () => {
    const columns = columnsFor(names);
    expect(cellMarkup(columns, "completedAt")).toContain("2026");
    expect(cellMarkup(columns, "source")).toContain("Production database");
    expect(cellMarkup(columns, "kind")).toContain(t.kinds.ON_DEMAND);
    expect(cellMarkup(columns, "externalName")).toContain("backup_20261205T060000");
  });

  test("a run of a removed source says so", () => {
    expect(cellMarkup(columnsFor(new Map()), "source")).toContain(t.runs.unknownSource);
  });
});
