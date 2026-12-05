import { afterAll, beforeEach, describe, expect, mock, test } from "bun:test";
import { renderToStaticMarkup } from "react-dom/server";
import { NextIntlClientProvider } from "next-intl";
import { createLoader } from "nuqs/server";
import en from "@/locales/en.json";
import type {
  BackupRun,
  BackupRunListParams,
  BackupSource,
  BackupSourceListParams,
} from "../schemas";

// Who the reader is and what the server answers are stand-ins; the page, its
// tables, the access rule and the messages are real.
let role: "OWNER" | "ADMIN" | "MEMBER" | "GUEST";
let sources: BackupSource[];
let runs: BackupRun[];
let sourceParams: BackupSourceListParams | undefined;
let runParams: BackupRunListParams | undefined;
/** The URL's search params; each hook reads them through its own parsers. */
let query: Record<string, string>;

const ORGANIZATION_ID = "org-1";

function makeSource(overrides: Partial<BackupSource> = {}): BackupSource {
  return {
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
    status: "HEALTHY",
    retentionDays: 7,
    geoRedundant: true,
    earliestRestoreAt: "2026-11-28T09:00:00Z",
    lastBackupAt: "2026-12-05T06:00:00Z",
    lastSyncedAt: "2026-12-05T09:00:00Z",
    lastError: null,
    createdById: "u1",
    createdAt: "2026-12-01T09:30:00Z",
    updatedAt: "2026-12-05T09:00:00Z",
    ...overrides,
  };
}

const run: BackupRun = {
  id: "r1",
  sourceId: "s1",
  externalName: "backup_20261205T060000",
  kind: "FULL",
  completedAt: "2026-12-05T06:00:00Z",
  syncedAt: "2026-12-05T09:00:00Z",
};

const actualGetMe = { ...(await import("@oba/shared/features/users/hooks/use-get-me")) };
const actualBackups = { ...(await import("../hooks/use-backups")) };
const actualNuqs = { ...(await import("nuqs")) };

const idleQuery = {
  isPending: false,
  isError: false,
  isFetching: false,
  refetch: () => Promise.resolve(),
};
const idleMutation = {
  isPending: false,
  mutate: () => undefined,
  mutateAsync: () => Promise.resolve(),
};

mock.module("@oba/shared/features/users/hooks/use-get-me", () => ({
  ...actualGetMe,
  useGetMe: () => ({
    data: {
      data: {
        defaultOrganizationId: ORGANIZATION_ID,
        organizations: [{ id: ORGANIZATION_ID, name: "Acme", role }],
      },
    },
  }),
}));
mock.module("../hooks/use-backups", () => ({
  ...actualBackups,
  useBackupSources: (params: BackupSourceListParams) => {
    sourceParams = params;
    return { ...idleQuery, data: { data: sources } };
  },
  useBackupRuns: (params: BackupRunListParams) => {
    runParams = params;
    return {
      ...idleQuery,
      data: {
        data: runs,
        pagination: {
          totalElements: runs.length,
          totalPages: runs.length ? 1 : 0,
          currentPage: 1,
          pageSize: 25,
          first: true,
          last: true,
          empty: runs.length === 0,
        },
      },
    };
  },
  useAzureConnections: () => ({ ...idleQuery, data: { data: [] } }),
  useSyncBackupSource: () => idleMutation,
  useCreateBackupSource: () => idleMutation,
  useDeleteBackupSource: () => idleMutation,
}));

mock.module("nuqs", () => ({
  ...actualNuqs,
  useQueryStates: (parsers: Parameters<typeof createLoader>[0]) => [
    createLoader(parsers)(query),
    () => Promise.resolve(new URLSearchParams()),
  ],
}));

afterAll(() => {
  mock.module("@oba/shared/features/users/hooks/use-get-me", () => actualGetMe);
  mock.module("../hooks/use-backups", () => actualBackups);
  mock.module("nuqs", () => actualNuqs);
});

const { BackupOverview } = await import("./backup-overview");
const { BackupAccessGate } = await import("./backup-access-gate");

const t = en.backupRuns;

function markup(): string {
  return renderToStaticMarkup(
    <NextIntlClientProvider locale="en" messages={en} timeZone="UTC">
      <BackupAccessGate>
        <BackupOverview />
      </BackupAccessGate>
    </NextIntlClientProvider>
  );
}

beforeEach(() => {
  query = {};
  role = "MEMBER";
  sources = [makeSource()];
  runs = [run];
});

describe("BackupOverview without sources", () => {
  beforeEach(() => {
    sources = [];
    runs = [];
  });

  test("a MEMBER reads why it is empty and gets no add button", () => {
    const html = markup();
    expect(html).toContain(t.sources.emptyTitle);
    expect(html).toContain(t.sources.emptyMember);
    expect(html).not.toContain(t.add.open);
    expect(html).toContain(t.runs.emptyTitle);
  });

  test("an ADMIN gets the add button in the header and in the empty state", () => {
    role = "ADMIN";
    const html = markup();
    expect(html).toContain(t.sources.emptyAdmin);
    expect(html.split(t.add.open).length - 1).toBe(2);
  });
});

describe("BackupOverview with sources", () => {
  test("a MEMBER sees the source and its run read-only", () => {
    const html = markup();
    expect(html).toContain("Production database");
    expect(html).toContain("prod-db");
    expect(html).toContain(t.statuses.HEALTHY);
    expect(html).toContain("7 days");
    expect(html).toContain(t.sources.yes);
    expect(html).toContain("backup_20261205T060000");
    expect(html).toContain(t.kinds.FULL);
    expect(html).not.toContain(t.add.open);
    expect(html).not.toContain(t.sources.sync);
    expect(html).not.toContain(`${t.sources.delete}:`);
  });

  test.each(["ADMIN", "OWNER"] as const)("an %s gets add, sync and delete", (value) => {
    role = value;
    const html = markup();
    expect(html).toContain(t.add.open);
    expect(html).toContain(`${t.sources.sync}: Production database`);
    expect(html).toContain(`${t.sources.delete}: Production database`);
  });

  test("a failing source shows its error code as text, escaped", () => {
    sources = [
      makeSource({
        status: "FAILING",
        lastError: "AZR_UPS_006<img src=x onerror=alert(1)>",
        retentionDays: null,
        geoRedundant: null,
        lastBackupAt: null,
      }),
    ];
    const html = markup();
    expect(html).toContain(t.statuses.FAILING);
    expect(html).toContain("AZR_UPS_006&lt;img src=x onerror=alert(1)&gt;");
    expect(html).not.toContain("<img");
    expect(html).toContain(t.sources.never);
  });

  test("a known error code gets its sentence on hover", () => {
    sources = [makeSource({ status: "FAILING", lastError: "AZR_UPS_006" })];
    const html = markup();
    expect(html).toContain(`title="${t.errors.azureRefused.replaceAll("'", "&#x27;")}"`);
  });

  test("the error line shows only for a failing source", () => {
    sources = [makeSource({ status: "STALE", lastError: "AZR_UPS_005" })];
    const html = markup();
    expect(html).toContain(t.statuses.STALE);
    expect(html).not.toContain("AZR_UPS_005");
  });
});

describe("BackupOverview sorting", () => {
  /** The header cells of the page, in order: the sources table, then the runs table. */
  function headers(html: string): string[] {
    return [...html.matchAll(/<th[^>]*>.*?<\/th>/g)].map((match) => match[0]);
  }

  test("both lists ask the server for their default order", () => {
    markup();
    expect(sourceParams).toEqual({ sortBy: "name", sortDirection: "asc" });
    expect(runParams).toEqual({
      page: 1,
      amount: 25,
      sortBy: "completedAt",
      sortDirection: "desc",
    });
  });

  test("both lists ask the server for the filters, sort and page the URL names", () => {
    query = {
      sourcesSortBy: "lastBackupAt",
      sourcesSortDirection: "desc",
      sourceId: "s1",
      kind: "FULL",
      sortBy: "externalName",
      sortDirection: "asc",
      page: "2",
    };
    const html = markup();
    expect(sourceParams).toEqual({ sortBy: "lastBackupAt", sortDirection: "desc" });
    expect(runParams).toEqual({
      page: 2,
      amount: 25,
      sortBy: "externalName",
      sortDirection: "asc",
      sourceId: "s1",
      kind: "FULL",
    });
    // The source the runs are filtered to is highlighted.
    expect(html).toContain("bg-primary/5");
  });

  test("the columns the server sorts by have sortable headers, the default one marked", () => {
    const sortable = headers(markup())
      .filter((cell) => cell.includes("group/sortable"))
      .map((cell) => ({ sorted: cell.includes("text-primary"), html: cell }));
    const columns = t.sources.columns;
    const runColumns = t.runs.columns;
    const labels = [
      columns.name,
      columns.status,
      columns.lastBackup,
      columns.retention,
      columns.lastSynced,
      runColumns.completedAt,
      runColumns.kind,
      runColumns.name,
    ];
    expect(sortable).toHaveLength(labels.length);
    labels.forEach((label, index) => expect(sortable[index]?.html).toContain(label));
    expect(sortable.filter((cell) => cell.sorted).map((cell) => cell.html)).toEqual([
      expect.stringContaining(columns.name),
      expect.stringContaining(runColumns.completedAt),
    ]);
  });
});

describe("BackupAccessGate", () => {
  test("a GUEST gets the no-access state instead of the page", () => {
    role = "GUEST";
    const html = markup();
    expect(html).toContain(t.noAccess.title);
    expect(html).not.toContain(t.sources.title);
  });
});
