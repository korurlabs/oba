import { describe, expect, test } from "bun:test";
import type { ReactNode } from "react";
import { renderToStaticMarkup } from "react-dom/server";
import { NextIntlClientProvider } from "next-intl";
import type { ColumnDef } from "@tanstack/react-table";
import en from "@/locales/en.json";
import type { BackupRunListResponse, BackupSourceListResponse } from "../schemas";
import { useBackupRunColumns, type BackupRunColumnsVariant } from "./use-backup-run-columns";

const t = en.backupRuns;

const run: BackupRunListResponse = {
  id: "r1",
  sourceId: "s1",
  externalName: "3f2b1c4d-job",
  startedBy: "MANUAL",
  status: "COMPLETED",
  startedAt: "2026-12-08T04:00:00Z",
  finishedAt: "2026-12-08T04:07:00Z",
  durationSeconds: 420,
  errorCode: null,
  syncedAt: "2026-12-08T12:16:00Z",
};

const fileStorage: BackupSourceListResponse = {
  id: "s1",
  name: "contosodocs",
  system: "AZURE_STORAGE_BLOB",
  resourceName: "contosodocs",
  status: "HEALTHY",
  statusReason: "RECENT_BACKUP",
  lastError: null,
  lastBackupAt: "2026-12-08T04:07:00Z",
  lastSyncedAt: "2026-12-08T12:16:00Z",
  retentionDays: 90,
  schedulePeriod: "P1D",
  containerCount: 5,
  vaultName: "contoso-backup-vault",
};

const postgres: BackupSourceListResponse = {
  ...fileStorage,
  name: "contoso-postgres",
  system: "AZURE_POSTGRESQL_FLEXIBLE",
  resourceName: "contoso-postgres",
  schedulePeriod: null,
  containerCount: null,
  vaultName: null,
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
  variant: BackupRunColumnsVariant,
  sources: ReadonlyMap<string, BackupSourceListResponse> = new Map()
): ColumnDef<BackupRunListResponse, unknown>[] {
  let captured: ColumnDef<BackupRunListResponse, unknown>[] = [];
  function Probe() {
    captured = useBackupRunColumns({ variant, sources });
    return null;
  }
  renderToStaticMarkup(wrap(<Probe />));
  return captured;
}

function cellMarkup(
  columns: ColumnDef<BackupRunListResponse, unknown>[],
  id: string,
  row: BackupRunListResponse = run
): string {
  const column = columns.find((candidate) => candidate.id === id);
  if (!column || typeof column.cell !== "function") throw new Error(`no cell for ${id}`);
  const render = column.cell as (context: unknown) => ReactNode;
  function Cell() {
    return <>{render({ row: { original: row } })}</>;
  }
  return renderToStaticMarkup(wrap(<Cell />));
}

describe("useBackupRunColumns, all sources", () => {
  const sources = new Map([["s1", fileStorage]]);

  test("lists Started, What was backed up, Copied to, Started by and Status", () => {
    expect(columnsFor("all", sources).map((column) => column.id)).toEqual([
      "startedAt",
      "source",
      "copiedTo",
      "startedBy",
      "status",
    ]);
  });

  test("only the columns read from the source list cannot be sorted", () => {
    for (const column of columnsFor("all", sources)) {
      const sortable = column.enableSorting !== false;
      expect(sortable).toBe(column.id !== "source" && column.id !== "copiedTo");
    }
  });

  test("a file storage run names the account, its containers and the vault", () => {
    const columns = columnsFor("all", sources);
    expect(cellMarkup(columns, "source")).toContain("contosodocs");
    expect(cellMarkup(columns, "source")).toContain("File storage · 5 containers");
    expect(cellMarkup(columns, "copiedTo")).toContain("contoso-backup-vault");
    expect(cellMarkup(columns, "copiedTo")).toContain(t.runs.copiedTo.vault);
    expect(cellMarkup(columns, "startedBy")).toContain(t.startedBy.MANUAL);
    expect(cellMarkup(columns, "status")).toContain(t.runStatuses.COMPLETED);
  });

  test("a PostgreSQL run was copied to the storage Azure manages for the server", () => {
    const html = cellMarkup(columnsFor("all", new Map([["s1", postgres]])), "copiedTo");
    expect(html).toContain(t.runs.copiedTo.azureStorage);
    expect(html).toContain(t.runs.copiedTo.azureStorageDetail);
  });

  test("a run of a removed source says so", () => {
    expect(cellMarkup(columnsFor("all"), "source")).toContain(t.runs.unknownSource);
  });
});

describe("useBackupRunColumns, one source", () => {
  test("lists Started, Finished, Duration, Started by, Status and the Azure job", () => {
    expect(columnsFor("source").map((column) => column.id)).toEqual([
      "startedAt",
      "finishedAt",
      "duration",
      "startedBy",
      "status",
      "externalName",
    ]);
  });

  test("the duration reads in minutes, and as not known when Azure gave none", () => {
    const columns = columnsFor("source");
    expect(cellMarkup(columns, "duration")).toContain("7 min");
    expect(cellMarkup(columns, "duration", { ...run, durationSeconds: null })).toContain(
      t.notKnown
    );
  });

  test("a run in progress has no finish time yet", () => {
    const html = cellMarkup(columnsFor("source"), "finishedAt", {
      ...run,
      status: "IN_PROGRESS",
      finishedAt: null,
    });
    expect(html).toContain(t.notKnown);
  });
});
