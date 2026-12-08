import { afterAll, beforeEach, describe, expect, mock, test } from "bun:test";
import type { ReactNode } from "react";
import { renderToStaticMarkup } from "react-dom/server";
import { NextIntlClientProvider } from "next-intl";
import { createLoader } from "nuqs/server";
import { ApiError } from "@oba/shared/api/axios";
import en from "@/locales/en.json";
import type {
  BackupRunListParams,
  BackupRunListResponse,
  BackupSourceDetailResponse,
} from "../schemas";

// Who the reader is and what the server answers are stand-ins; the page, its
// cards, the access rule and the messages are real.
let role: "OWNER" | "ADMIN" | "MEMBER";
let source: BackupSourceDetailResponse | undefined;
let sourceError: Error | null;
let runs: BackupRunListResponse[];
let runParams: BackupRunListParams | undefined;
let query: Record<string, string>;

const ORGANIZATION_ID = "org-1";

const fileStorage: BackupSourceDetailResponse = {
  id: "s2",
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
  containerCount: 2,
  vaultName: "contoso-backup-vault",
  connectionId: "c1",
  connectionName: "Contoso",
  resourceId:
    "/subscriptions/00000000-0000-0000-0000-000000000000/resourceGroups/rg-backup/providers/Microsoft.Storage/storageAccounts/contosodocs",
  subscriptionId: "00000000-0000-0000-0000-000000000000",
  subscriptionName: "Contoso",
  resourceGroup: "rg-backup",
  geoRedundant: null,
  earliestRestoreAt: null,
  vaultResourceGroup: "rg-backup-vault",
  backupInstanceId: "instance-1",
  vaultCopyEnabled: true,
  autoProtectContainers: true,
  pointInTimeRestoreDays: 30,
  versioningEnabled: true,
  blobSoftDeleteDays: 35,
  containerSoftDeleteDays: 7,
  scheduleTime: "04:00",
  containers: [
    { id: "k1", name: "default", inVaultCopy: true },
    { id: "k2", name: "otak-container", inVaultCopy: false },
  ],
  createdById: null,
  createdAt: "2026-12-01T00:00:00Z",
  updatedAt: "2026-12-08T12:16:00Z",
};

const postgres: BackupSourceDetailResponse = {
  ...fileStorage,
  id: "s1",
  name: "Production database",
  system: "AZURE_POSTGRESQL_FLEXIBLE",
  resourceName: "prod-db",
  retentionDays: 7,
  schedulePeriod: null,
  containerCount: null,
  vaultName: null,
  geoRedundant: false,
  vaultResourceGroup: null,
  backupInstanceId: null,
  vaultCopyEnabled: null,
  autoProtectContainers: null,
  pointInTimeRestoreDays: null,
  versioningEnabled: null,
  blobSoftDeleteDays: null,
  containerSoftDeleteDays: null,
  scheduleTime: null,
  containers: [],
};

const run: BackupRunListResponse = {
  id: "r1",
  sourceId: "s2",
  externalName: "job-0001",
  startedBy: "SCHEDULED",
  status: "COMPLETED",
  startedAt: "2026-12-08T04:00:00Z",
  finishedAt: "2026-12-08T04:07:00Z",
  durationSeconds: 420,
  errorCode: null,
  syncedAt: "2026-12-08T12:16:00Z",
};

const actualGetMe = { ...(await import("@oba/shared/features/users/hooks/use-get-me")) };
const actualBackups = { ...(await import("../hooks/use-backups")) };
const actualNuqs = { ...(await import("nuqs")) };
const actualNavigation = { ...(await import("@oba/shared/libs/i18n/navigation")) };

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
  useBackupSource: () => ({
    isPending: !source && !sourceError,
    isError: sourceError !== null,
    error: sourceError,
    isFetching: false,
    refetch: () => Promise.resolve(),
    data: source ? { data: source } : undefined,
  }),
  useBackupRuns: (params: BackupRunListParams) => {
    runParams = params;
    return {
      isPending: false,
      isError: false,
      isFetching: false,
      refetch: () => Promise.resolve(),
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
  useSyncBackupSource: () => idleMutation,
  useDeleteBackupSource: () => idleMutation,
}));
mock.module("@oba/shared/libs/i18n/navigation", () => ({
  ...actualNavigation,
  useRouter: () => ({ push: () => undefined }),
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

const { BackupSourceDetail } = await import("./backup-source-detail");

const t = en.backupRuns;

function markup(sourceId = "s2"): string {
  return renderToStaticMarkup(
    <NextIntlClientProvider locale="en" messages={en} timeZone="UTC">
      <BackupSourceDetail sourceId={sourceId} />
    </NextIntlClientProvider>
  );
}

beforeEach(() => {
  role = "MEMBER";
  source = fileStorage;
  sourceError = null;
  runs = [run];
  runParams = undefined;
  query = {};
});

describe("BackupSourceDetail for file storage", () => {
  test("shows the breadcrumb, the status and why, and where the source lives", () => {
    const html = markup();
    expect(html).toContain('href="/backup-runs"');
    expect(html).toContain(t.detail.breadcrumb);
    expect(html).toContain(t.statuses.HEALTHY);
    expect(html).toContain(t.reasons.RECENT_BACKUP);
    expect(html).toContain("Contoso / rg-backup");
  });

  test("shows both protection layers in plain words, each On", () => {
    const html = markup();
    expect(html).toContain(t.protection.storageBlob.offsite.title);
    expect(html).toContain(t.protection.storageBlob.builtIn.title);
    expect(html).toContain(
      "A full copy of all 2 containers is stored in contoso-backup-vault, separate from the storage account."
    );
    expect(html).toContain("Made every day at 04:00 UTC; each copy is kept 90 days.");
    expect(html).toContain(
      "Deleted files can be recovered for 35 days, deleted containers for 7 days."
    );
    expect(html.split(`>${t.on}<`).length - 1).toBe(4);
  });

  test("lists each container with whether the vault copies it", () => {
    const html = markup();
    expect(html).toContain(t.containers.columns.inVaultCopy);
    expect(html).toContain("otak-container");
    expect(html).toContain(`>${t.yes}<`);
    expect(html).toContain(`>${t.no}<`);
  });

  test("lists the source's runs with the explainer, unfiltered by who started them", () => {
    query = { sourceId: "other", startedBy: "MANUAL" };
    const html = markup();
    expect(runParams?.sourceId).toBe("s2");
    expect(runParams?.startedBy).toBeUndefined();
    expect(html).toContain(t.runs.columns.azureJob);
    expect(html).toContain("job-0001");
    expect(html).toContain("<b>contoso-backup-vault</b>");
    expect(html).toContain(t.explainer.restoreVault);
  });

  test("a MEMBER gets no check or remove button; an ADMIN gets both", () => {
    expect(markup()).not.toContain(t.sources.sync);
    role = "ADMIN";
    const html = markup();
    expect(html).toContain(t.sources.sync);
    expect(html).toContain(t.detail.remove);
  });
});

describe("BackupSourceDetail for PostgreSQL", () => {
  test("shows its own protection and no Containers card", () => {
    source = postgres;
    const html = markup("s1");
    expect(html).toContain("Roll the server back to any moment in the last 7 days.");
    expect(html).toContain(t.protection.postgres.geoRedundancy.title);
    expect(html).toContain(`>${t.off}<`);
    expect(html).not.toContain(t.containers.title);
  });
});

describe("BackupSourceDetail for a source it cannot read", () => {
  test("an unknown or foreign id shows the not-found state", () => {
    source = undefined;
    sourceError = new ApiError("Not found", { status: 404, code: "KAZ_NOT_023" });
    const html = markup("missing");
    expect(html).toContain(t.detail.notFoundTitle);
    expect(html).toContain(t.detail.back);
  });

  test("any other failure offers a retry instead", () => {
    source = undefined;
    sourceError = new ApiError("Boom", { status: 500, code: "GEN_INT_001" });
    const html = markup();
    expect(html).not.toContain(t.detail.notFoundTitle);
    expect(html).toContain(en.errors.somethingWentWrong);
  });
});
