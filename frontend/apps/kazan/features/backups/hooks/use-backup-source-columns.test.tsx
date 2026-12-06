import { describe, expect, test } from "bun:test";
import type { ReactNode } from "react";
import { renderToStaticMarkup } from "react-dom/server";
import { NextIntlClientProvider } from "next-intl";
import type { ColumnDef } from "@tanstack/react-table";
import en from "@/locales/en.json";
import type { BackupSource } from "../schemas";
import { useBackupSourceColumns } from "./use-backup-source-columns";

const t = en.backupRuns;

const source: BackupSource = {
  id: "s1",
  connectionId: "c1",
  connectionName: "Production tenant",
  system: "AZURE_POSTGRESQL_FLEXIBLE",
  resourceId:
    "/subscriptions/3f2b1c4d-5e6f-4a7b-8c9d-0e1f2a3b4c5d/resourceGroups/prod/providers/Microsoft.DBforPostgreSQL/flexibleServers/prod-db",
  subscriptionId: "3f2b1c4d-5e6f-4a7b-8c9d-0e1f2a3b4c5d",
  resourceGroup: "prod",
  serverName: "prod-db",
  name: "Production database",
  status: "FAILING",
  retentionDays: 7,
  geoRedundant: true,
  earliestRestoreAt: "2026-11-28T09:00:00Z",
  lastBackupAt: "2026-12-05T06:00:00Z",
  lastSyncedAt: null,
  lastError: "AZR_UPS_006",
  createdById: "u1",
  createdAt: "2026-12-01T09:30:00Z",
  updatedAt: "2026-12-05T09:00:00Z",
};

function wrap(children: ReactNode) {
  return (
    <NextIntlClientProvider locale="en" messages={en} timeZone="UTC">
      {children}
    </NextIntlClientProvider>
  );
}

/** Reads the columns the hook builds, then renders one cell of one column. */
function columnsFor(
  canManage: boolean,
  syncingIds: ReadonlySet<string> = new Set()
): ColumnDef<BackupSource, unknown>[] {
  let captured: ColumnDef<BackupSource, unknown>[] = [];
  function Probe() {
    captured = useBackupSourceColumns({
      canManage,
      syncingIds,
      onSync: () => undefined,
      onDelete: () => undefined,
    });
    return null;
  }
  renderToStaticMarkup(wrap(<Probe />));
  return captured;
}

function cellMarkup(columns: ColumnDef<BackupSource, unknown>[], id: string): string {
  const column = columns.find((candidate) => candidate.id === id);
  if (!column || typeof column.cell !== "function") throw new Error(`no cell for ${id}`);
  const render = column.cell as (context: unknown) => ReactNode;
  function Cell() {
    return <>{render({ row: { original: source } })}</>;
  }
  return renderToStaticMarkup(wrap(<Cell />));
}

describe("useBackupSourceColumns", () => {
  test("column ids are the server sortBy values, the actions only for an admin", () => {
    const ids = [
      "name",
      "status",
      "lastBackupAt",
      "earliestRestoreAt",
      "retentionDays",
      "geoRedundant",
      "lastSyncedAt",
    ];
    expect(columnsFor(false).map((column) => column.id)).toEqual(ids);
    expect(columnsFor(true).map((column) => column.id)).toEqual([...ids, "actions"]);
  });

  test("earliest restore, geo-redundancy and actions cannot be sorted, the others can", () => {
    const unsorted = ["earliestRestoreAt", "geoRedundant", "actions"];
    for (const column of columnsFor(true)) {
      expect(column.enableSorting !== false).toBe(!unsorted.includes(column.id ?? ""));
    }
  });

  test("the last synced header uses the sync verb", () => {
    const column = columnsFor(false).find((candidate) => candidate.id === "lastSyncedAt");
    expect(column?.header).toBe(t.sources.columns.lastSynced);
  });

  test("a time shows as a full date and time, a missing one as never", () => {
    const columns = columnsFor(false);
    const lastBackup = cellMarkup(columns, "lastBackupAt");
    expect(lastBackup).toContain("2026");
    expect(lastBackup).not.toContain(t.sources.never);
    expect(cellMarkup(columns, "lastSyncedAt")).toContain(t.sources.never);
  });

  test("a failing source shows its code with the sentence on hover", () => {
    const html = cellMarkup(columnsFor(false), "status");
    expect(html).toContain(">AZR_UPS_006<");
    expect(html).toContain(`title="${t.errors.azureRefused.replaceAll("'", "&#x27;")}"`);
  });

  test("an admin gets sync and delete, named by source; a running sync waits", () => {
    const html = cellMarkup(columnsFor(true), "actions");
    expect(html).toContain(`aria-label="${t.sources.sync}: Production database"`);
    expect(html).toContain(`aria-label="${t.sources.delete}: Production database"`);
    expect(cellMarkup(columnsFor(true, new Set(["s1"])), "actions")).toContain('aria-busy="true"');
  });
});
