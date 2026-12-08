import { afterAll, afterEach, beforeEach, describe, expect, mock, test } from "bun:test";
import { createContext, useContext, type ReactNode } from "react";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { NextIntlClientProvider } from "next-intl";
import { ApiError } from "@oba/shared/api/axios";
import type { ApiResponse } from "@oba/shared/schema";
import { cleanup, renderLive, type Screen } from "@oba/shared/testing/live-render";
import en from "@/locales/en.json";
import type {
  AzureConnection,
  BackupSourceDetailResponse,
  BackupSourceRequest,
  BackupVaultCreateRequest,
  BackupVaultDetailResponse,
} from "../schemas";

// The dialog shell and the radio group need a browser, so they render in
// place as plain parts. The form, its validation, the real create hooks, the
// query cache and the messages are real; the API and the toasts are recorded.
type Toast = { kind: "success" | "info" | "error"; message: string };

let toasts: Toast[];
let vaultRequests: BackupVaultCreateRequest[];
let sourceRequests: BackupSourceRequest[];
let vaultAnswer: () => Promise<ApiResponse<BackupVaultDetailResponse>>;
let closed: number;

const SUBSCRIPTION = "00000000-0000-0000-0000-000000000000";
const POSTGRES_ID = `/subscriptions/${SUBSCRIPTION}/resourceGroups/rg/providers/Microsoft.DBforPostgreSQL/flexibleServers/prod-db`;
const VAULT_ID = `/subscriptions/${SUBSCRIPTION}/resourceGroups/rg/providers/Microsoft.DataProtection/backupVaults/contoso-backup-vault`;

const connection: AzureConnection = {
  id: "c1",
  name: "Contoso",
  tenantId: "tenant",
  status: "CONNECTED",
  subscriptions: [{ subscriptionId: SUBSCRIPTION, displayName: "Contoso", state: "Enabled" }],
};

const actualApi = { ...(await import("../api")) };
const actualSonner = { ...(await import("sonner")) };
const actualDialog = { ...(await import("@/components/ui/dialog")) };
const actualRadio = { ...(await import("@/components/ui/radio-group")) };

const ok = <T,>(data: T): ApiResponse<T> => ({ success: true, message: "ok", data });
const passthrough = ({ children }: { children?: ReactNode }) => <div>{children}</div>;
const RadioContext = createContext<(value: string) => void>(() => undefined);

mock.module("../api", () => ({
  ...actualApi,
  listAzureConnections: () => Promise.resolve(ok([connection])),
  createBackupVault: (data: BackupVaultCreateRequest) => {
    vaultRequests.push(data);
    return vaultAnswer();
  },
  createBackupSource: (data: BackupSourceRequest) => {
    sourceRequests.push(data);
    return Promise.resolve(ok({ name: "Production database" } as BackupSourceDetailResponse));
  },
}));
mock.module("sonner", () => ({
  ...actualSonner,
  toast: {
    ...actualSonner.toast,
    success: (message: string) => toasts.push({ kind: "success", message }),
    info: (message: string) => toasts.push({ kind: "info", message }),
    error: (message: string) => toasts.push({ kind: "error", message }),
  },
}));
mock.module("@/components/ui/dialog", () => ({
  ...actualDialog,
  Dialog: ({ open, children }: { open: boolean; children?: ReactNode }) =>
    open ? <div>{children}</div> : null,
  DialogContent: passthrough,
  DialogHeader: passthrough,
  DialogFooter: passthrough,
  DialogTitle: ({ children }: { children: ReactNode }) => <h2>{children}</h2>,
  DialogDescription: ({ children }: { children: ReactNode }) => <p>{children}</p>,
}));
mock.module("@/components/ui/radio-group", () => ({
  ...actualRadio,
  RadioGroup: ({
    onValueChange,
    children,
  }: {
    onValueChange: (value: string) => void;
    children?: ReactNode;
  }) => <RadioContext.Provider value={onValueChange}>{children}</RadioContext.Provider>,
  RadioGroupItem: ({ id, value }: { id: string; value: string }) => {
    const choose = useContext(RadioContext);
    return <button type="button" id={id} onClick={() => choose(value)} />;
  },
}));
afterAll(() => {
  mock.module("../api", () => actualApi);
  mock.module("sonner", () => actualSonner);
  mock.module("@/components/ui/dialog", () => actualDialog);
  mock.module("@/components/ui/radio-group", () => actualRadio);
});
afterEach(cleanup);

const { BackupSourceDialog } = await import("./backup-source-dialog");

const t = en.backupRuns;

async function openDialog(): Promise<Screen> {
  const screen = await renderLive(
    <QueryClientProvider
      client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}
    >
      <NextIntlClientProvider locale="en" messages={en} timeZone="UTC">
        <BackupSourceDialog open onOpenChange={(open) => (closed += open ? 0 : 1)} />
      </NextIntlClientProvider>
    </QueryClientProvider>
  );
  await screen.settle();
  return screen;
}

async function chooseVault(screen: Screen): Promise<void> {
  await screen.byAttribute("id", "backup-target-VAULT")[0]?.click();
}

async function typeResourceId(screen: Screen, value: string): Promise<void> {
  await screen.byAttribute("name", "resourceId")[0]?.change(value);
  await screen.settle();
}

async function submit(screen: Screen): Promise<void> {
  await screen.byTag("form")[0]?.submit();
  await screen.settle();
}

function vaultResponse(name: string, sourceNames: string[]): BackupVaultDetailResponse {
  return {
    id: "v1",
    name,
    resourceId: VAULT_ID,
    sources: sourceNames.map((sourceName: string) => ({ id: sourceName, name: sourceName })),
  };
}

beforeEach(() => {
  toasts = [];
  vaultRequests = [];
  sourceRequests = [];
  closed = 0;
  vaultAnswer = () => Promise.resolve(ok(vaultResponse("contoso-backup-vault", ["a", "b", "c"])));
});

describe("BackupSourceDialog target switch", () => {
  test("starts on PostgreSQL with the display name field and its submit label", async () => {
    const screen = await openDialog();
    expect(screen.text()).toContain(t.add.targets.POSTGRES);
    expect(screen.text()).toContain(t.add.targets.VAULT);
    expect(screen.text()).toContain(t.add.name);
    expect(screen.text()).toContain(t.add.submit);
    expect(screen.text()).not.toContain(t.add.submitVault);
  });

  test("choosing the vault hides the display name and changes the hint and submit label", async () => {
    const screen = await openDialog();
    await chooseVault(screen);
    await screen.settle();
    expect(screen.text()).not.toContain(t.add.name);
    expect(screen.text()).toContain(t.add.vaultResourceIdHint);
    expect(screen.text()).toContain(t.add.submitVault);
    expect(screen.byAttribute("name", "name")).toHaveLength(0);
  });

  test("an id typed for PostgreSQL is refused once the vault is chosen", async () => {
    const screen = await openDialog();
    await typeResourceId(screen, POSTGRES_ID);
    expect(screen.text()).not.toContain(t.errors.resourceIdFormat);
    await chooseVault(screen);
    await screen.settle();
    expect(screen.text()).toContain(t.errors.vaultResourceIdFormat);
    expect(screen.byText(t.add.submitVault)?.disabled).toBe(true);
  });
});

describe("BackupSourceDialog submitting a vault", () => {
  test("sends the connection and the vault id and closes with the added-sources toast", async () => {
    const screen = await openDialog();
    await chooseVault(screen);
    await typeResourceId(screen, VAULT_ID);
    await submit(screen);
    expect(vaultRequests).toEqual([{ connectionId: "c1", resourceId: VAULT_ID }]);
    expect(sourceRequests).toEqual([]);
    expect(toasts).toEqual([{ kind: "success", message: "3 sources added from contoso-backup-vault" }]);
    expect(closed).toBe(1);
  });

  test("a vault that adds nothing shows the none toast", async () => {
    vaultAnswer = () => Promise.resolve(ok(vaultResponse("contoso-backup-vault", [])));
    const screen = await openDialog();
    await chooseVault(screen);
    await typeResourceId(screen, VAULT_ID);
    await submit(screen);
    expect(toasts).toEqual([
      { kind: "info", message: t.toast.vaultAddedNone.replace("{vault}", "contoso-backup-vault") },
    ]);
    expect(closed).toBe(1);
  });

  test("a PostgreSQL submit goes to the source endpoint, not the vault one", async () => {
    const screen = await openDialog();
    await typeResourceId(screen, POSTGRES_ID);
    await submit(screen);
    expect(sourceRequests).toEqual([{ connectionId: "c1", resourceId: POSTGRES_ID }]);
    expect(vaultRequests).toEqual([]);
  });

  const refusals: [string, number, string][] = [
    ["AZR_VAL_004", 422, t.errors.notBackupVault],
    ["AZR_NOT_004", 404, t.errors.vaultNotFound],
    ["KAZ_NOT_031", 404, t.errors.vaultNoLongerFollowed],
  ];
  for (const [code, status, sentence] of refusals) {
    test(`${code} shows its own sentence in the dialog, keeps it open and shows no toast`, async () => {
      vaultAnswer = () => Promise.reject(new ApiError("Refused", { status, code }));
      const screen = await openDialog();
      await chooseVault(screen);
      await typeResourceId(screen, VAULT_ID);
      await submit(screen);
      expect(screen.text()).toContain(sentence);
      expect(toasts).toEqual([]);
      expect(closed).toBe(0);
    });
  }

  test("an unknown refusal shows the server's message", async () => {
    vaultAnswer = () => Promise.reject(new ApiError("Server said no", { status: 500, code: "X" }));
    const screen = await openDialog();
    await chooseVault(screen);
    await typeResourceId(screen, VAULT_ID);
    await submit(screen);
    expect(screen.text()).toContain("Server said no");
  });
});
