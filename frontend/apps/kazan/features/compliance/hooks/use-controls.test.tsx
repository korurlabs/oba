import { afterAll, beforeEach, describe, expect, mock, test } from "bun:test";
import { renderToStaticMarkup } from "react-dom/server";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { NextIntlClientProvider } from "next-intl";
import { ApiError } from "@oba/shared/api/axios";
import type { ApiResponse } from "@oba/shared/schema";
import en from "@/locales/en.json";
import type { Control, ControlUpdateRequest } from "../schemas";

// The control writes go through stand-ins for the API and the toasts are
// recorded; the hooks, the query cache and the messages are real.
type Sent = { call: string; controlId: string; body: unknown };
type Toast = {
  kind: "success" | "error";
  message: string;
  action?: { label: string; onClick: () => void };
};

let sent: Sent[];
let toasts: Toast[];
let answer: () => Promise<ApiResponse<Control>>;
let listAnswer: () => Promise<ApiResponse<Control[]>>;

const actualApi = { ...(await import("../api")) };
const actualSonner = { ...(await import("sonner")) };

mock.module("../api", () => ({
  ...actualApi,
  updateControl: (controlId: string, body: unknown) => {
    sent.push({ call: "update", controlId, body });
    return answer();
  },
  setControlOutcome: (controlId: string, body: unknown) => {
    sent.push({ call: "outcome", controlId, body });
    return answer();
  },
  setControlStatus: (controlId: string, body: unknown) => {
    sent.push({ call: "status", controlId, body });
    return answer();
  },
  listControls: () => listAnswer(),
}));
mock.module("sonner", () => ({
  ...actualSonner,
  toast: {
    ...actualSonner.toast,
    success: (message: string) => toasts.push({ kind: "success", message }),
    error: (message: string, options?: { action?: Toast["action"] }) =>
      toasts.push({ kind: "error", message, action: options?.action }),
  },
}));
afterAll(() => {
  mock.module("../api", () => actualApi);
  mock.module("sonner", () => actualSonner);
});

const { CONTROL_KEYS, reloadControl, useSetControlOutcome, useSetControlStatus, useUpdateControl } =
  await import("./use-controls");

function makeControl(overrides: Partial<Control> = {}): Control {
  return {
    id: "c-1",
    key: "KCTL-01",
    number: 1,
    name: "MFA",
    description: null,
    expected: "MFA everywhere",
    weight: 10,
    category: "IDENTITY",
    outcome: "FAIL",
    status: "DONE",
    version: 3,
    updatedAt: "2026-11-25T08:30:00Z",
    ...overrides,
  };
}

const staleError = () =>
  new ApiError("Control was changed", {
    status: 409,
    code: "KAZ_STA_031",
    errorValues: { controlId: "c-1", version: 4 },
  });

const update: ControlUpdateRequest = {
  name: "MFA",
  description: null,
  expected: "MFA everywhere",
  weight: 10,
  category: "IDENTITY",
  outcome: "PASS",
  status: "DONE",
  version: 3,
};

function newCache(): QueryClient {
  const queryClient = new QueryClient({
    defaultOptions: { queries: { retry: false }, mutations: { retry: false } },
  });
  queryClient.setQueryData(CONTROL_KEYS.list(), {
    success: true,
    message: "ok",
    data: [makeControl()],
  });
  return queryClient;
}

/** Renders once to obtain the hook's result, bound to the given cache. */
function renderHook<T>(queryClient: QueryClient, useHook: () => T): T {
  let result: T | undefined;
  function Probe() {
    result = useHook();
    return null;
  }
  renderToStaticMarkup(
    <QueryClientProvider client={queryClient}>
      <NextIntlClientProvider locale="en" messages={en} timeZone="UTC">
        <Probe />
      </NextIntlClientProvider>
    </QueryClientProvider>
  );
  if (result === undefined) throw new Error("the probe did not render");
  return result;
}

beforeEach(() => {
  sent = [];
  toasts = [];
  answer = async () => ({ success: true, message: "ok", data: makeControl({ version: 4 }) });
  listAnswer = async () => ({
    success: true,
    message: "ok",
    data: [makeControl({ version: 4, name: "MFA for all" })],
  });
});

describe("control writes send the version", () => {
  test("outcome and status send the version of the control they were picked on", async () => {
    const queryClient = newCache();
    const setOutcome = renderHook(queryClient, useSetControlOutcome);
    const setStatus = renderHook(queryClient, useSetControlStatus);

    await setOutcome.mutateAsync({ controlId: "c-1", outcome: "PASS", version: 3 });
    await setStatus.mutateAsync({ controlId: "c-1", status: "IN_PROGRESS", version: 4 });

    expect(sent).toEqual([
      { call: "outcome", controlId: "c-1", body: { outcome: "PASS", version: 3 } },
      { call: "status", controlId: "c-1", body: { status: "IN_PROGRESS", version: 4 } },
    ]);
  });

  test("a saved edit refetches the controls, so the next save uses the new version", async () => {
    const queryClient = newCache();
    await renderHook(queryClient, useUpdateControl).mutateAsync({ controlId: "c-1", data: update });

    expect(sent).toEqual([{ call: "update", controlId: "c-1", body: update }]);
    expect(toasts).toEqual([{ kind: "success", message: en.compliance.toast.updated }]);
    expect(queryClient.getQueryState(CONTROL_KEYS.list())?.isInvalidated).toBe(true);
  });
});

describe("the saved control goes into the cache", () => {
  function cachedList(queryClient: QueryClient, key: readonly unknown[]) {
    return queryClient.getQueryData<ApiResponse<Control[]>>(key)?.data;
  }

  test("after a status save every cached list carries the answer's version, and an outcome save sends it", async () => {
    const queryClient = newCache();
    const other = makeControl({ id: "c-0", key: "KCTL-00", version: 9 });
    const last = makeControl({ id: "c-2", key: "KCTL-02", version: 1 });
    queryClient.setQueryData(CONTROL_KEYS.list(), {
      success: true,
      message: "ok",
      data: [other, makeControl(), last],
    });
    queryClient.setQueryData(CONTROL_KEYS.list("IN_PROGRESS"), {
      success: true,
      message: "ok",
      data: [makeControl({ status: "IN_PROGRESS" }), last],
    });
    queryClient.setQueryData(CONTROL_KEYS.list("DONE"), {
      success: true,
      message: "ok",
      data: [other, makeControl()],
    });
    answer = async () => ({
      success: true,
      message: "ok",
      data: makeControl({ status: "IN_PROGRESS", version: 4 }),
    });

    await renderHook(queryClient, useSetControlStatus).mutateAsync({
      controlId: "c-1",
      status: "IN_PROGRESS",
      version: 3,
    });

    // Replaced in place, order kept; the list of its old status no longer holds it.
    expect(cachedList(queryClient, CONTROL_KEYS.list())?.map((c) => [c.id, c.version])).toEqual([
      ["c-0", 9],
      ["c-1", 4],
      ["c-2", 1],
    ]);
    expect(
      cachedList(queryClient, CONTROL_KEYS.list("IN_PROGRESS"))?.map((c) => [c.id, c.version])
    ).toEqual([
      ["c-1", 4],
      ["c-2", 1],
    ]);
    expect(cachedList(queryClient, CONTROL_KEYS.list("DONE"))?.map((c) => c.id)).toEqual(["c-0"]);
    // The refetch still runs for what the answer does not show.
    expect(queryClient.getQueryState(CONTROL_KEYS.list())?.isInvalidated).toBe(true);

    // The inline outcome select reads the control from the cached list.
    const cached = cachedList(queryClient, CONTROL_KEYS.list())?.find((c) => c.id === "c-1");
    answer = async () => ({ success: true, message: "ok", data: makeControl({ version: 5 }) });
    await renderHook(queryClient, useSetControlOutcome).mutateAsync({
      controlId: "c-1",
      outcome: "PASS",
      version: cached?.version ?? -1,
    });

    expect(sent.at(-1)).toEqual({
      call: "outcome",
      controlId: "c-1",
      body: { outcome: "PASS", version: 4 },
    });
    expect(cachedList(queryClient, CONTROL_KEYS.list())?.[1]?.version).toBe(5);
  });

  test("a saved edit writes the answer into the list", async () => {
    const queryClient = newCache();
    answer = async () => ({
      success: true,
      message: "ok",
      data: makeControl({ name: "MFA for all", version: 4 }),
    });
    await renderHook(queryClient, useUpdateControl).mutateAsync({ controlId: "c-1", data: update });

    const saved = cachedList(queryClient, CONTROL_KEYS.list())?.[0];
    expect(saved?.version).toBe(4);
    expect(saved?.name).toBe("MFA for all");
  });

  test("a refused save leaves the cached control as it was", async () => {
    answer = async () => {
      throw staleError();
    };
    const queryClient = newCache();
    await expect(
      renderHook(queryClient, useSetControlStatus).mutateAsync({
        controlId: "c-1",
        status: "IN_PROGRESS",
        version: 3,
      })
    ).rejects.toThrow();

    expect(cachedList(queryClient, CONTROL_KEYS.list())?.[0]?.version).toBe(3);
  });
});

describe("a stale save", () => {
  test("toasts the changed-by-someone-else message with a Reload action and refetches nothing yet", async () => {
    answer = async () => {
      throw staleError();
    };
    const queryClient = newCache();
    const reloads: string[] = [];
    const updateControl = renderHook(queryClient, () =>
      useUpdateControl({ onReload: () => reloads.push("reload") })
    );

    // The dialog closes only from a successful save, so a refused one leaves it open.
    let closed = false;
    await expect(
      updateControl.mutateAsync({ controlId: "c-1", data: update }).then(() => {
        closed = true;
      })
    ).rejects.toThrow("Control was changed");
    expect(closed).toBe(false);

    expect(toasts).toHaveLength(1);
    expect(toasts[0]?.kind).toBe("error");
    expect(toasts[0]?.message).toBe(
      "This control was changed by someone else. Reload to see the latest version."
    );
    expect(toasts[0]?.action?.label).toBe(en.compliance.toast.reload);
    expect(queryClient.getQueryState(CONTROL_KEYS.list())?.isInvalidated).toBe(false);

    toasts[0]?.action?.onClick();
    expect(reloads).toEqual(["reload"]);
  });

  test("on an inline outcome change, Reload refetches the control list", async () => {
    answer = async () => {
      throw staleError();
    };
    const queryClient = newCache();
    await expect(
      renderHook(queryClient, useSetControlOutcome).mutateAsync({
        controlId: "c-1",
        outcome: "PASS",
        version: 3,
      })
    ).rejects.toThrow();

    expect(toasts[0]?.message).toBe(en.compliance.errors.stale);
    toasts[0]?.action?.onClick();
    expect(queryClient.getQueryState(CONTROL_KEYS.list())?.isInvalidated).toBe(true);
  });
});

describe("reloadControl", () => {
  test("returns the latest copy of the control from a fresh read", async () => {
    const latest = await reloadControl(newCache(), "c-1");
    expect(latest?.version).toBe(4);
    expect(latest?.name).toBe("MFA for all");
  });

  test("returns undefined when the control is gone", async () => {
    listAnswer = async () => ({ success: true, message: "ok", data: [] });
    expect(await reloadControl(newCache(), "c-1")).toBeUndefined();
  });

  test("rejects when the list cannot be read", async () => {
    listAnswer = async () => {
      throw new Error("offline");
    };
    await expect(reloadControl(newCache(), "c-1")).rejects.toThrow("offline");
  });
});
