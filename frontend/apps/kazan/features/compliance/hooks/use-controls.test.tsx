import { afterAll, beforeEach, describe, expect, mock, test } from "bun:test";
import { renderToStaticMarkup } from "react-dom/server";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { NextIntlClientProvider } from "next-intl";
import { ApiError } from "@oba/shared/api/axios";
import type { ApiResponse } from "@oba/shared/schema";
import en from "@/locales/en.json";
import type { ControlDetailResponse, ControlListResponse, ControlUpdateRequest } from "../schemas";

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
let answer: () => Promise<ApiResponse<ControlDetailResponse>>;
let detailAnswer: () => Promise<ApiResponse<ControlDetailResponse>>;
let listAnswer: () => Promise<ApiResponse<ControlListResponse[]>>;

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
  getControl: (controlId: string) => {
    sent.push({ call: "get", controlId, body: undefined });
    return detailAnswer();
  },
  deleteControl: async (controlId: string) => {
    sent.push({ call: "delete", controlId, body: undefined });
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

const {
  CONTROL_KEYS,
  reloadControl,
  useDeleteControl,
  useSetControlOutcome,
  useSetControlStatus,
  useUpdateControl,
} = await import("./use-controls");

function makeControl(overrides: Partial<ControlListResponse> = {}): ControlListResponse {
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
    updatedAt: "2026-11-25T08:30:00Z",
    ...overrides,
  };
}

function makeDetail(overrides: Partial<ControlDetailResponse> = {}): ControlDetailResponse {
  return {
    ...makeControl(),
    requirementIds: ["r-1", "r-2"],
    assetIds: [],
    version: 3,
    ...overrides,
  };
}

const ok = <T,>(data: T): ApiResponse<T> => ({ success: true, message: "ok", data });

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
  requirementIds: ["r-1", "r-2"],
  assetIds: [],
  version: 3,
};

function newCache(): QueryClient {
  const queryClient = new QueryClient({
    defaultOptions: { queries: { retry: false }, mutations: { retry: false } },
  });
  queryClient.setQueryData(CONTROL_KEYS.list(), ok([makeControl()]));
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
  answer = async () => ok(makeDetail({ version: 4 }));
  detailAnswer = async () => ok(makeDetail());
  listAnswer = async () => ok([makeControl({ name: "MFA for all" })]);
});

function cachedList(queryClient: QueryClient, key: readonly unknown[]) {
  return queryClient.getQueryData<ApiResponse<ControlListResponse[]>>(key)?.data;
}

function cachedDetail(queryClient: QueryClient, controlId = "c-1") {
  return queryClient.getQueryData<ApiResponse<ControlDetailResponse>>(
    CONTROL_KEYS.detail(controlId)
  )?.data;
}

describe("outcome and status take the version from the detail", () => {
  test("without a cached detail they read it first and send its version", async () => {
    const queryClient = newCache();
    await renderHook(queryClient, useSetControlOutcome).mutateAsync({
      controlId: "c-1",
      outcome: "PASS",
    });

    expect(sent).toEqual([
      { call: "get", controlId: "c-1", body: undefined },
      { call: "outcome", controlId: "c-1", body: { outcome: "PASS", version: 3 } },
    ]);
  });

  test("the next save sends the version of the previous answer without reading again", async () => {
    const queryClient = newCache();
    await renderHook(queryClient, useSetControlOutcome).mutateAsync({
      controlId: "c-1",
      outcome: "PASS",
    });
    await renderHook(queryClient, useSetControlStatus).mutateAsync({
      controlId: "c-1",
      status: "IN_PROGRESS",
    });

    expect(sent.map((call) => call.call)).toEqual(["get", "outcome", "status"]);
    expect(sent.at(-1)?.body).toEqual({ status: "IN_PROGRESS", version: 4 });
  });

  test("a cached detail at version 0 still sends the version", async () => {
    const queryClient = newCache();
    queryClient.setQueryData(CONTROL_KEYS.detail("c-1"), ok(makeDetail({ version: 0 })));
    await renderHook(queryClient, useSetControlStatus).mutateAsync({
      controlId: "c-1",
      status: "IN_PROGRESS",
    });

    expect(sent).toEqual([
      { call: "status", controlId: "c-1", body: { status: "IN_PROGRESS", version: 0 } },
    ]);
  });

  test("an invalidated detail is read again before the save", async () => {
    const queryClient = newCache();
    queryClient.setQueryData(CONTROL_KEYS.detail("c-1"), ok(makeDetail({ version: 1 })));
    await queryClient.invalidateQueries({
      queryKey: CONTROL_KEYS.detail("c-1"),
      refetchType: "none",
    });
    detailAnswer = async () => ok(makeDetail({ version: 6 }));
    await renderHook(queryClient, useSetControlOutcome).mutateAsync({
      controlId: "c-1",
      outcome: "PASS",
    });

    expect(sent.map((call) => call.call)).toEqual(["get", "outcome"]);
    expect(sent.at(-1)?.body).toEqual({ outcome: "PASS", version: 6 });
  });

  test("a control that cannot be read is not written", async () => {
    detailAnswer = async () => {
      throw new ApiError("Control not found", { status: 404, code: "KAZ_NOT_020" });
    };
    const queryClient = newCache();
    await expect(
      renderHook(queryClient, useSetControlOutcome).mutateAsync({
        controlId: "c-1",
        outcome: "PASS",
      })
    ).rejects.toThrow();

    expect(sent.map((call) => call.call)).toEqual(["get"]);
    expect(toasts).toEqual([{ kind: "error", message: en.compliance.errors.notFound }]);
  });
});

describe("the saved control goes into the cache", () => {
  test("a status answer replaces the detail and patches every cached list row", async () => {
    const queryClient = newCache();
    const other = makeControl({ id: "c-0", key: "KCTL-00" });
    const last = makeControl({ id: "c-2", key: "KCTL-02" });
    queryClient.setQueryData(CONTROL_KEYS.list(), ok([other, makeControl(), last]));
    queryClient.setQueryData(
      CONTROL_KEYS.list("IN_PROGRESS"),
      ok([makeControl({ status: "IN_PROGRESS" }), last])
    );
    queryClient.setQueryData(CONTROL_KEYS.list("DONE"), ok([other, makeControl()]));
    answer = async () =>
      ok(makeDetail({ status: "IN_PROGRESS", version: 4, updatedAt: "2026-12-06T10:00:00Z" }));

    await renderHook(queryClient, useSetControlStatus).mutateAsync({
      controlId: "c-1",
      status: "IN_PROGRESS",
    });

    expect(cachedDetail(queryClient)?.version).toBe(4);
    expect(cachedDetail(queryClient)?.requirementIds).toEqual(["r-1", "r-2"]);
    // Replaced in place as a list row, order kept; the list of its old status no longer holds it.
    const all = cachedList(queryClient, CONTROL_KEYS.list());
    expect(all?.map((c) => [c.id, c.status])).toEqual([
      ["c-0", "DONE"],
      ["c-1", "IN_PROGRESS"],
      ["c-2", "DONE"],
    ]);
    expect(all?.[1]).toEqual(
      makeControl({ status: "IN_PROGRESS", updatedAt: "2026-12-06T10:00:00Z" })
    );
    expect(cachedList(queryClient, CONTROL_KEYS.list("IN_PROGRESS"))?.map((c) => c.id)).toEqual([
      "c-1",
      "c-2",
    ]);
    expect(cachedList(queryClient, CONTROL_KEYS.list("DONE"))?.map((c) => c.id)).toEqual(["c-0"]);
    // The lists refetch for what the answer does not show; the detail is the answer itself.
    expect(queryClient.getQueryState(CONTROL_KEYS.list())?.isInvalidated).toBe(true);
    expect(queryClient.getQueryState(CONTROL_KEYS.detail("c-1"))?.isInvalidated).toBe(false);
  });

  test("a saved edit sends the body as built, writes the answer and refetches the lists", async () => {
    const queryClient = newCache();
    answer = async () => ok(makeDetail({ name: "MFA for all", version: 4 }));
    await renderHook(queryClient, useUpdateControl).mutateAsync({ controlId: "c-1", data: update });

    expect(sent).toEqual([{ call: "update", controlId: "c-1", body: update }]);
    expect(toasts).toEqual([{ kind: "success", message: en.compliance.toast.updated }]);
    expect(cachedDetail(queryClient)?.version).toBe(4);
    expect(cachedList(queryClient, CONTROL_KEYS.list())?.[0]?.name).toBe("MFA for all");
    expect(queryClient.getQueryState(CONTROL_KEYS.list())?.isInvalidated).toBe(true);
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
      })
    ).rejects.toThrow();

    expect(cachedDetail(queryClient)?.version).toBe(3);
    expect(cachedList(queryClient, CONTROL_KEYS.list())?.[0]).toEqual(makeControl());
  });

  test("a delete drops the cached detail", async () => {
    const queryClient = newCache();
    queryClient.setQueryData(CONTROL_KEYS.detail("c-1"), ok(makeDetail()));
    await renderHook(queryClient, useDeleteControl).mutateAsync("c-1");

    expect(queryClient.getQueryState(CONTROL_KEYS.detail("c-1"))).toBeUndefined();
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

  test("on an inline outcome change, the retry reads the detail again and Reload refetches the list", async () => {
    answer = async () => {
      throw staleError();
    };
    const queryClient = newCache();
    const setOutcome = renderHook(queryClient, useSetControlOutcome);
    await expect(setOutcome.mutateAsync({ controlId: "c-1", outcome: "PASS" })).rejects.toThrow();

    expect(toasts[0]?.message).toBe(en.compliance.errors.stale);
    expect(queryClient.getQueryState(CONTROL_KEYS.detail("c-1"))?.isInvalidated).toBe(true);

    detailAnswer = async () => ok(makeDetail({ version: 4 }));
    answer = async () => ok(makeDetail({ version: 5 }));
    await setOutcome.mutateAsync({ controlId: "c-1", outcome: "PASS" });
    expect(sent.map((call) => call.call)).toEqual(["get", "outcome", "get", "outcome"]);
    expect(sent.at(-1)?.body).toEqual({ outcome: "PASS", version: 4 });

    toasts[0]?.action?.onClick();
    expect(queryClient.getQueryState(CONTROL_KEYS.list())?.isInvalidated).toBe(true);
  });
});

describe("reloadControl", () => {
  test("returns the latest detail from a fresh read and refetches the lists", async () => {
    const queryClient = newCache();
    queryClient.setQueryData(CONTROL_KEYS.detail("c-1"), ok(makeDetail({ version: 1 })));
    detailAnswer = async () => ok(makeDetail({ version: 4, name: "MFA for all" }));
    const latest = await reloadControl(queryClient, "c-1");

    expect(latest.version).toBe(4);
    expect(latest.name).toBe("MFA for all");
    expect(latest.requirementIds).toEqual(["r-1", "r-2"]);
    expect(cachedDetail(queryClient)?.version).toBe(4);
    expect(queryClient.getQueryState(CONTROL_KEYS.list())?.isInvalidated).toBe(true);
  });

  test("rejects with the not-found error when the control is gone", async () => {
    detailAnswer = async () => {
      throw new ApiError("Control not found", { status: 404, code: "KAZ_NOT_020" });
    };
    await expect(reloadControl(newCache(), "c-1")).rejects.toThrow("Control not found");
  });

  test("rejects when the control cannot be read", async () => {
    detailAnswer = async () => {
      throw new Error("offline");
    };
    await expect(reloadControl(newCache(), "c-1")).rejects.toThrow("offline");
  });
});
