import { afterAll, describe, expect, mock, test } from "bun:test";
import type { ReactNode } from "react";
import { renderToStaticMarkup } from "react-dom/server";
import { NextIntlClientProvider } from "next-intl";
import type { ColumnDef } from "@tanstack/react-table";
import en from "@/locales/en.json";
import type { BackupSourceListResponse } from "../schemas";

const actualNavigation = { ...(await import("@oba/shared/libs/i18n/navigation")) };
mock.module("@oba/shared/libs/i18n/navigation", () => ({
  ...actualNavigation,
  Link: ({ children, href }: { children: ReactNode; href: string }) => (
    <a href={href}>{children}</a>
  ),
}));
afterAll(() => {
  mock.module("@oba/shared/libs/i18n/navigation", () => actualNavigation);
});

const { useBackupSourceColumns } = await import("./use-backup-source-columns");

const t = en.backupRuns;

const source: BackupSourceListResponse = {
  id: "s1",
  name: "Production database",
  system: "AZURE_POSTGRESQL_FLEXIBLE",
  resourceName: "prod-db",
  status: "FAILING",
  statusReason: "CHECK_FAILED",
  lastError: "AZR_UPS_006",
  lastBackupAt: "2026-12-05T06:00:00Z",
  lastSyncedAt: null,
  retentionDays: 7,
  schedulePeriod: null,
  containerCount: null,
  vaultName: null,
};

const fileStorage: BackupSourceListResponse = {
  ...source,
  id: "s2",
  name: "contosodocs",
  system: "AZURE_STORAGE_BLOB",
  resourceName: "contosodocs",
  status: "HEALTHY",
  statusReason: "RECENT_BACKUP",
  lastError: null,
  retentionDays: 90,
  schedulePeriod: "P1D",
  containerCount: 5,
  vaultName: "contoso-backup-vault",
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
): ColumnDef<BackupSourceListResponse, unknown>[] {
  let captured: ColumnDef<BackupSourceListResponse, unknown>[] = [];
  function Probe() {
    captured = useBackupSourceColumns({
      canManage,
      syncingIds,
      onSync: () => undefined,
    });
    return null;
  }
  renderToStaticMarkup(wrap(<Probe />));
  return captured;
}

function cellMarkup(
  columns: ColumnDef<BackupSourceListResponse, unknown>[],
  id: string,
  row: BackupSourceListResponse = source
): string {
  const column = columns.find((candidate) => candidate.id === id);
  if (!column || typeof column.cell !== "function") throw new Error(`no cell for ${id}`);
  const render = column.cell as (context: unknown) => ReactNode;
  function Cell() {
    return <>{render({ row: { original: row } })}</>;
  }
  return renderToStaticMarkup(wrap(<Cell />));
}

describe("useBackupSourceColumns", () => {
  test("column ids are the server sortBy values, the actions only for an admin", () => {
    const ids = ["name", "status", "lastBackupAt", "retentionDays", "lastSyncedAt"];
    expect(columnsFor(false).map((column) => column.id)).toEqual(ids);
    expect(columnsFor(true).map((column) => column.id)).toEqual([...ids, "actions"]);
  });

  test("only the actions cannot be sorted", () => {
    for (const column of columnsFor(true)) {
      expect(column.enableSorting !== false).toBe(column.id !== "actions");
    }
  });

  test("the last check is named as a check with Azure", () => {
    const column = columnsFor(false).find((candidate) => candidate.id === "lastSyncedAt");
    expect(column?.header).toBe(t.sources.columns.lastChecked);
  });

  test("the name opens the source's page above its type line", () => {
    const columns = columnsFor(false);
    const postgresName = cellMarkup(columns, "name");
    expect(postgresName).toContain('href="/backup-runs/s1"');
    expect(postgresName).toContain(t.types.AZURE_POSTGRESQL_FLEXIBLE);
    expect(cellMarkup(columns, "name", fileStorage)).toContain("File storage · 5 containers");
  });

  test("protection says how often a copy is made and how long it is kept", () => {
    const columns = columnsFor(false);
    expect(cellMarkup(columns, "retentionDays")).toContain("Daily · kept 7 days");
    expect(cellMarkup(columns, "retentionDays", fileStorage)).toContain(
      "Daily copy · kept 90 days"
    );
    expect(cellMarkup(columns, "retentionDays", { ...fileStorage, retentionDays: null })).toContain(
      t.notKnown
    );
  });

  test("the status says why", () => {
    const html = cellMarkup(columnsFor(false), "status", fileStorage);
    expect(html).toContain(t.statuses.HEALTHY);
    expect(html).toContain(t.reasons.RECENT_BACKUP);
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

  test("an admin gets Check Azure now, named by source; a running check waits", () => {
    const html = cellMarkup(columnsFor(true), "actions");
    expect(html).toContain(`aria-label="${t.sources.sync}: Production database"`);
    expect(html).toContain(t.sources.sync);
    expect(cellMarkup(columnsFor(true, new Set(["s1"])), "actions")).toContain('aria-busy="true"');
  });
});
