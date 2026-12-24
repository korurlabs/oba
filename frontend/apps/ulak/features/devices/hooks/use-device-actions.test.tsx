import { afterAll, beforeEach, describe, expect, mock, test } from "bun:test";
import { renderToStaticMarkup } from "react-dom/server";
import { ApiError } from "@oba/shared/api/axios";
import { DEVICE_KEYS } from "./query-keys";

// React Query is replaced by a recorder: the hooks hand their options back,
// and the test runs them as React Query does after a request, so it reads
// which caches an action refreshes and which toast the user sees.
type Key = readonly unknown[];
type MutationOptions = {
  gcTime?: number;
  onSuccess: (data: unknown, variables: never) => unknown;
  onError: (error: Error, variables: never) => unknown;
};

const invalidated: Key[] = [];
const removed: Key[] = [];
const toasts: { kind: string; message: string }[] = [];

const queryClient = {
  invalidateQueries: ({ queryKey }: { queryKey: Key }) => {
    invalidated.push(queryKey);
    return Promise.resolve();
  },
  removeQueries: ({ queryKey }: { queryKey: Key }) => {
    removed.push(queryKey);
  },
};

const actualQuery = { ...(await import("@tanstack/react-query")) };
const actualIntl = { ...(await import("next-intl")) };
const actualSonner = { ...(await import("sonner")) };

mock.module("@tanstack/react-query", () => ({
  ...actualQuery,
  useQueryClient: () => queryClient,
  useMutation: (options: MutationOptions) => options,
}));
mock.module("next-intl", () => ({
  ...actualIntl,
  useTranslations: () => (key: string) => key,
}));
mock.module("sonner", () => ({
  ...actualSonner,
  toast: {
    success: (message: string) => toasts.push({ kind: "success", message }),
    error: (message: string) => toasts.push({ kind: "error", message }),
  },
}));

afterAll(() => {
  mock.module("@tanstack/react-query", () => actualQuery);
  mock.module("next-intl", () => actualIntl);
  mock.module("sonner", () => actualSonner);
});

const hooks = await import("./use-device-actions");

const ORG = "org-1";
const ID = "dev-1";

function build(hook: () => unknown): MutationOptions {
  let result: unknown;
  function Probe() {
    result = hook();
    return null;
  }
  renderToStaticMarkup(<Probe />);
  return result as MutationOptions;
}

beforeEach(() => {
  invalidated.length = 0;
  removed.length = 0;
  toasts.length = 0;
});

describe("useDeviceAction", () => {
  test("refreshes the device, its history and the list after a queued action", async () => {
    await build(() => hooks.useDeviceAction(ORG, ID, "erase")).onSuccess(
      undefined,
      undefined as never
    );

    expect(toasts).toEqual([{ kind: "success", message: "erase.success" }]);
    expect(invalidated).toEqual([
      DEVICE_KEYS.detail(ORG, ID),
      DEVICE_KEYS.deviceCommands(ORG, ID),
      DEVICE_KEYS.lists(ORG),
    ]);
  });

  test("explains each known refusal, else shows the API's message or the fallback", async () => {
    const lock = build(() => hooks.useDeviceAction(ORG, ID, "lock"));
    const refusals: [string, number][] = [
      ["DEV_API_001", 400],
      ["DEV_STA_001", 409],
      ["DEV_STA_004", 409],
      ["GEN_API_004", 429],
    ];
    for (const [code, status] of refusals) {
      await lock.onError(new ApiError("Refused", { status, code }), undefined as never);
    }
    await lock.onError(new ApiError("Insufficient role", { status: 403 }), undefined as never);
    await lock.onError(new Error(""), undefined as never);

    expect(toasts.map((toast) => toast.message)).toEqual([
      "actions.serialMismatch",
      "actions.noEnrollment",
      "actions.alreadyRetiring",
      "actions.budgetSpent",
      "Insufficient role",
      "actions.error",
    ]);
    expect(invalidated).toEqual([]);
  });

  test("drops a device that no longer exists and refreshes the list", async () => {
    await build(() => hooks.useDeviceAction(ORG, ID, "retire")).onError(
      new ApiError("Not found", { status: 404, code: "DEV_NOT_001" }),
      undefined as never
    );

    expect(toasts).toEqual([{ kind: "error", message: "detail.notFound" }]);
    expect(removed).toEqual([DEVICE_KEYS.detail(ORG, ID)]);
    expect(invalidated).toEqual([DEVICE_KEYS.lists(ORG)]);
  });
});

describe("useRevealFileVaultKey", () => {
  test("keeps no revealed key after the dialog unmounts", () => {
    const reveal = build(() => hooks.useRevealFileVaultKey(ORG, ID));

    expect(reveal.gcTime).toBe(0);
  });

  test("refreshes the history, which shows the rotation the reveal asked for", async () => {
    await build(() => hooks.useRevealFileVaultKey(ORG, ID)).onSuccess(
      { data: { recoveryKey: "ABCD-EFGH" } },
      undefined as never
    );

    expect(invalidated).toEqual([DEVICE_KEYS.deviceCommands(ORG, ID)]);
    expect(toasts).toEqual([]);
  });

  test("explains a Mac without a key and a missing Apple connection", async () => {
    const reveal = build(() => hooks.useRevealFileVaultKey(ORG, ID));
    await reveal.onError(
      new ApiError("Not found", { status: 404, code: "DEV_NOT_003" }),
      undefined as never
    );
    await reveal.onError(
      new ApiError("Not found", { status: 404, code: "APL_NOT_001" }),
      undefined as never
    );

    expect(toasts.map((toast) => toast.message)).toEqual([
      "actions.noRecoveryKey",
      "actions.noAppleConnection",
    ]);
  });
});

describe("useSyncDevice", () => {
  test("confirms the queued inventory and refreshes the history", async () => {
    const sync = build(() => hooks.useSyncDevice(ORG, ID));

    await sync.onSuccess({ data: [{ id: "cmd-1" }] }, undefined as never);

    expect(toasts).toEqual([{ kind: "success", message: "success" }]);
    expect(invalidated).toEqual([DEVICE_KEYS.deviceCommands(ORG, ID)]);
  });

  test("says when every inventory command was still waiting", async () => {
    await build(() => hooks.useSyncDevice(ORG, ID)).onSuccess({ data: [] }, undefined as never);

    expect(toasts).toEqual([{ kind: "success", message: "alreadyWaiting" }]);
  });

  test("explains a Mac without an active enrollment", async () => {
    await build(() => hooks.useSyncDevice(ORG, ID)).onError(
      new ApiError("Conflict", { status: 409, code: "DEV_STA_001" }),
      undefined as never
    );

    expect(toasts).toEqual([{ kind: "error", message: "actions.noEnrollment" }]);
    expect(invalidated).toEqual([]);
  });
});
