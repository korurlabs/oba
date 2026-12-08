import { afterAll, afterEach, beforeEach, describe, expect, mock, test } from "bun:test";
import type { ReactNode } from "react";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { NextIntlClientProvider } from "next-intl";
import { createLoader } from "nuqs/server";
import { ApiError } from "@oba/shared/api/axios";
import { cleanup, renderLive, type Screen } from "@oba/shared/testing/live-render";
import en from "@/locales/en.json";
import type { BackupSourceDetailResponse } from "../schemas";

// The actions of the detail page, played live: who may see them, the pending
// state of "Check Azure now", and Remove with its confirmation and its
// navigation. The read hooks, the router, the run table and the dialog shell
// are stand-ins; the page, the delete dialog, the real delete hook, the API
// stand-in and the messages are real.
type Toast = { kind: "success" | "error"; message: string };

let role: "ADMIN" | "MEMBER";
let isSyncing: boolean;
let syncedIds: string[];
let deletedIds: string[];
let deleteAnswer: () => Promise<void>;
let pushed: string[];
let toasts: Toast[];
let sourceReads: (string | null | undefined)[];
let sourceError: Error | null;

const ORGANIZATION_ID = "org-1";

const source = {
  id: "s2",
  name: "senseyprodsa",
  system: "AZURE_STORAGE_BLOB",
  resourceName: "senseyprodsa",
  status: "HEALTHY",
  statusReason: "RECENT_BACKUP",
  lastError: null,
  lastBackupAt: "2026-12-08T04:07:00Z",
  lastSyncedAt: "2026-12-08T12:16:00Z",
  retentionDays: 90,
  schedulePeriod: "P1D",
  containerCount: 0,
  vaultName: "senseybackupsa",
  connectionId: "c1",
  connectionName: "Sensey",
  resourceId: "/subscriptions/x/resourceGroups/rg/providers/Microsoft.Storage/storageAccounts/a",
  subscriptionId: "00000000-0000-0000-0000-000000000000",
  subscriptionName: "Sensey",
  resourceGroup: "sensey-prod-rg",
  geoRedundant: null,
  earliestRestoreAt: null,
  vaultResourceGroup: null,
  backupInstanceId: null,
  vaultCopyEnabled: true,
  autoProtectContainers: true,
  pointInTimeRestoreDays: 30,
  versioningEnabled: true,
  blobSoftDeleteDays: 35,
  containerSoftDeleteDays: 7,
  scheduleTime: "04:00",
  containers: [],
  createdById: null,
  createdAt: "2026-12-01T00:00:00Z",
  updatedAt: "2026-12-08T12:16:00Z",
} satisfies BackupSourceDetailResponse;

const actualGetMe = { ...(await import("@oba/shared/features/users/hooks/use-get-me")) };
const actualBackups = { ...(await import("../hooks/use-backups")) };
const actualApi = { ...(await import("../api")) };
const actualSonner = { ...(await import("sonner")) };
const actualNuqs = { ...(await import("nuqs")) };
const actualNavigation = { ...(await import("@oba/shared/libs/i18n/navigation")) };
const actualAlertDialog = { ...(await import("@/components/ui/alert-dialog")) };
const actualRunTable = { ...(await import("./backup-run-table")) };

const passthrough = ({ children }: { children?: ReactNode }) => <div>{children}</div>;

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
  useBackupSource: (sourceId: string | null | undefined) => {
    sourceReads.push(sourceId);
    return {
      isPending: false,
      isError: sourceError !== null,
      error: sourceError,
      isFetching: false,
      refetch: () => Promise.resolve(),
      data: sourceError ? undefined : { data: source },
    };
  },
  useBackupRuns: () => ({
    isPending: false,
    isError: false,
    isFetching: false,
    refetch: () => Promise.resolve(),
    data: { data: [], pagination: { totalElements: 0, totalPages: 0 } },
  }),
  useSyncBackupSource: () => ({
    isPending: isSyncing,
    mutate: (id: string) => syncedIds.push(id),
  }),
}));
mock.module("../api", () => ({
  ...actualApi,
  deleteBackupSource: (id: string) => {
    deletedIds.push(id);
    return deleteAnswer();
  },
}));
mock.module("sonner", () => ({
  ...actualSonner,
  toast: {
    ...actualSonner.toast,
    success: (message: string) => toasts.push({ kind: "success", message }),
    error: (message: string) => toasts.push({ kind: "error", message }),
  },
}));
mock.module("./backup-run-table", () => ({ ...actualRunTable, BackupRunTable: () => null }));
mock.module("@oba/shared/libs/i18n/navigation", () => ({
  ...actualNavigation,
  useRouter: () => ({ push: (path: string) => pushed.push(path) }),
  Link: ({ children, href }: { children: ReactNode; href: string }) => (
    <a href={href}>{children}</a>
  ),
}));
mock.module("nuqs", () => ({
  ...actualNuqs,
  useQueryStates: (parsers: Parameters<typeof createLoader>[0]) => [
    createLoader(parsers)({}),
    () => Promise.resolve(new URLSearchParams()),
  ],
}));
// The confirmation sits in a portal that needs a browser, so it renders in
// place while open.
mock.module("@/components/ui/alert-dialog", () => ({
  ...actualAlertDialog,
  AlertDialog: ({ open, children }: { open: boolean; children?: ReactNode }) =>
    open ? <div>{children}</div> : null,
  AlertDialogContent: passthrough,
  AlertDialogHeader: passthrough,
  AlertDialogFooter: passthrough,
  AlertDialogTitle: ({ children }: { children: ReactNode }) => <h2>{children}</h2>,
  AlertDialogDescription: ({ children }: { children: ReactNode }) => <p>{children}</p>,
  AlertDialogAction: ({
    children,
    onClick,
    disabled,
  }: {
    children?: ReactNode;
    onClick?: (event: { preventDefault: () => void }) => void;
    disabled?: boolean;
  }) => (
    <button type="button" onClick={onClick} disabled={disabled}>
      {children}
    </button>
  ),
  AlertDialogCancel: ({ children, disabled }: { children?: ReactNode; disabled?: boolean }) => (
    <button type="button" disabled={disabled}>
      {children}
    </button>
  ),
}));
afterAll(() => {
  mock.module("@oba/shared/features/users/hooks/use-get-me", () => actualGetMe);
  mock.module("../hooks/use-backups", () => actualBackups);
  mock.module("../api", () => actualApi);
  mock.module("sonner", () => actualSonner);
  mock.module("nuqs", () => actualNuqs);
  mock.module("@oba/shared/libs/i18n/navigation", () => actualNavigation);
  mock.module("@/components/ui/alert-dialog", () => actualAlertDialog);
  mock.module("./backup-run-table", () => actualRunTable);
});
afterEach(cleanup);

const { BackupSourceDetail } = await import("./backup-source-detail");

const t = en.backupRuns;

async function open(): Promise<Screen> {
  const screen = await renderLive(
    <QueryClientProvider client={new QueryClient()}>
      <NextIntlClientProvider locale="en" messages={en} timeZone="UTC">
        <BackupSourceDetail sourceId="s2" />
      </NextIntlClientProvider>
    </QueryClientProvider>
  );
  await screen.settle();
  return screen;
}

const confirmation = t.sources.deleteConfirm.replace("{name}", "senseyprodsa");

beforeEach(() => {
  role = "ADMIN";
  isSyncing = false;
  syncedIds = [];
  deletedIds = [];
  deleteAnswer = () => Promise.resolve();
  pushed = [];
  toasts = [];
  sourceReads = [];
  sourceError = null;
});

describe("Check Azure now on the detail page", () => {
  test("asks to check the source and is enabled while idle", async () => {
    const screen = await open();
    const button = screen.byText(t.sources.sync);
    expect(button?.disabled).toBe(false);
    await button?.click();
    expect(syncedIds).toEqual(["s2"]);
  });

  test("is disabled with a spinner while Azure is being asked, and a press does nothing", async () => {
    isSyncing = true;
    const screen = await open();
    const button = screen.byText(t.sources.sync);
    expect(button?.disabled).toBe(true);
    await button?.click();
    expect(syncedIds).toEqual([]);
  });
});

describe("Remove on the detail page", () => {
  test("asks for confirmation naming the source before anything is deleted", async () => {
    const screen = await open();
    expect(screen.text()).not.toContain(confirmation);
    await screen.byText(t.detail.remove)?.click();
    expect(screen.text()).toContain(t.sources.deleteTitle);
    expect(screen.text()).toContain(confirmation);
    expect(deletedIds).toEqual([]);
    expect(pushed).toEqual([]);
  });

  test("confirming deletes the source, shows the toast and goes back to /backup-runs", async () => {
    const screen = await open();
    await screen.byText(t.detail.remove)?.click();
    await screen.byText(t.sources.delete)?.click();
    await screen.settle();
    expect(deletedIds).toEqual(["s2"]);
    expect(toasts).toEqual([{ kind: "success", message: t.toast.deleted }]);
    expect(pushed).toEqual(["/backup-runs"]);
    // The removed source is no longer read and the page shows nothing while it leaves.
    expect(sourceReads.at(-1)).toBeNull();
    expect(screen.text()).toBe("");
  });

  test("a refused delete shows the error toast, stays on the page and does not navigate", async () => {
    deleteAnswer = () => Promise.reject(new ApiError("No", { status: 403, code: "ORG_SEC_003" }));
    const screen = await open();
    await screen.byText(t.detail.remove)?.click();
    await screen.byText(t.sources.delete)?.click();
    await screen.settle();
    expect(deletedIds).toEqual(["s2"]);
    expect(toasts).toHaveLength(1);
    expect(toasts[0]?.kind).toBe("error");
    expect(pushed).toEqual([]);
    expect(screen.text()).toContain("senseyprodsa");
  });

  test("a MEMBER sees neither Remove nor Check Azure now", async () => {
    role = "MEMBER";
    const screen = await open();
    expect(screen.byText(t.detail.remove)).toBeNull();
    expect(screen.byText(t.sources.sync)).toBeNull();
  });
});

describe("the not-found state", () => {
  test("offers a way back that goes to /backup-runs", async () => {
    sourceError = new ApiError("Not found", { status: 404, code: "KAZ_NOT_023" });
    const screen = await open();
    expect(screen.text()).toContain(t.detail.notFoundTitle);
    expect(screen.text()).toContain(t.detail.notFoundDescription);
    expect(screen.byText(t.detail.remove)).toBeNull();
    await screen
      .byTag("button")
      .find((button) => button.text === t.detail.back)
      ?.click();
    expect(pushed).toEqual(["/backup-runs"]);
  });
});
