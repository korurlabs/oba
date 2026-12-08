import { afterAll, beforeEach, describe, expect, mock, test } from "bun:test";
import type { ReactNode } from "react";
import { renderToStaticMarkup } from "react-dom/server";
import { NextIntlClientProvider } from "next-intl";
import { createLoader } from "nuqs/server";
import en from "@/locales/en.json";
import type {
  BackupRunListParams,
  BackupRunListResponse,
  BackupSourceListParams,
  BackupSourceListResponse,
} from "../schemas";

// Who the reader is and what the server answers are stand-ins; the page, its
// tables, the access rule and the messages are real.
let role: "OWNER" | "ADMIN" | "MEMBER" | "GUEST";
let sources: BackupSourceListResponse[];
let runs: BackupRunListResponse[];
let sourceParams: BackupSourceListParams | undefined;
let runParams: BackupRunListParams | undefined;
/** The URL's search params; each hook reads them through its own parsers. */
let query: Record<string, string>;

const ORGANIZATION_ID = "org-1";

function makeSource(overrides: Partial<BackupSourceListResponse> = {}): BackupSourceListResponse {
  return {
    id: "s1",
    name: "Production database",
    system: "AZURE_POSTGRESQL_FLEXIBLE",
    resourceName: "prod-db",
    status: "HEALTHY",
    statusReason: "RECENT_BACKUP",
    lastError: null,
    lastBackupAt: "2026-12-05T06:00:00Z",
    lastSyncedAt: "2026-12-05T09:00:00Z",
    retentionDays: 7,
    schedulePeriod: null,
    containerCount: null,
    vaultName: null,
    ...overrides,
  };
}

const fileStorage = makeSource({
  id: "s2",
  name: "contosodocs",
  system: "AZURE_STORAGE_BLOB",
  resourceName: "contosodocs",
  retentionDays: 90,
  schedulePeriod: "P1D",
  containerCount: 5,
  vaultName: "contoso-backup-vault",
});

const run: BackupRunListResponse = {
  id: "r1",
  sourceId: "s1",
  externalName: "backup_20261205T060000",
  startedBy: "SCHEDULED",
  status: "COMPLETED",
  startedAt: "2026-12-05T06:00:00Z",
  finishedAt: "2026-12-05T06:00:00Z",
  durationSeconds: null,
  errorCode: null,
  syncedAt: "2026-12-05T09:00:00Z",
};

const actualGetMe = { ...(await import("@oba/shared/features/users/hooks/use-get-me")) };
const actualBackups = { ...(await import("../hooks/use-backups")) };
const actualNuqs = { ...(await import("nuqs")) };
const actualNavigation = { ...(await import("@oba/shared/libs/i18n/navigation")) };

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
  useCreateBackupVault: () => idleMutation,
  useDeleteBackupSource: () => idleMutation,
}));
mock.module("@oba/shared/libs/i18n/navigation", () => ({
  ...actualNavigation,
  Link: ({
    children,
    href,
    className,
  }: {
    children: ReactNode;
    href: string;
    className?: string;
  }) => (
    <a href={href} className={className}>
      {children}
    </a>
  ),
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
  mock.module("@oba/shared/libs/i18n/navigation", () => actualNavigation);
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
  test("a MEMBER sees the source, its health and its run read-only", () => {
    const html = markup();
    expect(html).toContain("Production database");
    expect(html).toContain('href="/backup-runs/s1"');
    expect(html).toContain(t.types.AZURE_POSTGRESQL_FLEXIBLE);
    expect(html).toContain(t.statuses.HEALTHY);
    expect(html).toContain(t.reasons.RECENT_BACKUP);
    expect(html).toContain("Daily · kept 7 days");
    expect(html).toContain(t.runs.copiedTo.azureStorage);
    expect(html).toContain(t.runs.copiedTo.azureStorageDetail);
    expect(html).toContain(t.startedBy.SCHEDULED);
    expect(html).toContain(t.runStatuses.COMPLETED);
    expect(html).not.toContain(t.add.open);
    expect(html).not.toContain(t.sources.sync);
  });

  test("a file storage source shows its containers, its copy and where its runs went", () => {
    sources = [makeSource(), fileStorage];
    runs = [{ ...run, id: "r2", sourceId: "s2", startedBy: "MANUAL" }];
    const html = markup();
    expect(html).toContain("File storage · 5 containers");
    expect(html).toContain("Daily copy · kept 90 days");
    expect(html).toContain("contoso-backup-vault");
    expect(html).toContain(t.runs.copiedTo.vault);
    expect(html).toContain(t.startedBy.MANUAL);
  });

  test("a failed run says so in plain words with Azure's code below", () => {
    runs = [
      { ...run, status: "FAILED", finishedAt: null, errorCode: "UserErrorStorageAccountNotFound" },
    ];
    const html = markup();
    expect(html).toContain(t.runStatuses.FAILED);
    expect(html).toContain(t.runErrors.unknown.replaceAll("'", "&#x27;"));
    expect(html).toContain("UserErrorStorageAccountNotFound");
  });

  test("a run of a removed source says so", () => {
    runs = [{ ...run, sourceId: "gone" }];
    expect(markup()).toContain(t.runs.unknownSource);
  });

  test.each(["ADMIN", "OWNER"] as const)("an %s gets add and Check Azure now", (value) => {
    role = value;
    const html = markup();
    expect(html).toContain(t.add.open);
    expect(html).toContain(`${t.sources.sync}: Production database`);
  });

  test("a failing source shows its error code as text, escaped", () => {
    sources = [
      makeSource({
        status: "FAILING",
        lastError: "AZR_UPS_006<img src=x onerror=alert(1)>",
        statusReason: "CHECK_FAILED",
        retentionDays: null,
        lastBackupAt: null,
      }),
    ];
    const html = markup();
    expect(html).toContain(t.statuses.FAILING);
    expect(html).toContain(t.reasons.CHECK_FAILED);
    expect(html).toContain(t.notKnown);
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
    sources = [
      makeSource({
        status: "NEEDS_ATTENTION",
        statusReason: "LAST_BACKUP_TOO_OLD",
        lastError: "AZR_UPS_005",
      }),
    ];
    const html = markup();
    expect(html).toContain(t.statuses.NEEDS_ATTENTION);
    expect(html).toContain(t.reasons.LAST_BACKUP_TOO_OLD);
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
      sortBy: "startedAt",
      sortDirection: "desc",
    });
  });

  test("both lists ask the server for the filters, sort and page the URL names", () => {
    query = {
      sourcesSortBy: "lastBackupAt",
      sourcesSortDirection: "desc",
      sourceId: "s1",
      startedBy: "MANUAL",
      sortBy: "status",
      sortDirection: "asc",
      page: "2",
    };
    const html = markup();
    expect(sourceParams).toEqual({ sortBy: "lastBackupAt", sortDirection: "desc" });
    expect(runParams).toEqual({
      page: 2,
      amount: 25,
      sortBy: "status",
      sortDirection: "asc",
      sourceId: "s1",
      startedBy: "MANUAL",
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
      columns.protection,
      columns.lastChecked,
      runColumns.started,
      runColumns.startedBy,
      runColumns.status,
    ];
    expect(sortable).toHaveLength(labels.length);
    labels.forEach((label, index) => expect(sortable[index]?.html).toContain(label));
    expect(sortable.filter((cell) => cell.sorted).map((cell) => cell.html)).toEqual([
      expect.stringContaining(columns.name),
      expect.stringContaining(runColumns.started),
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
