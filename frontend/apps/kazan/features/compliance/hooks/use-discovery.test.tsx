import { afterAll, beforeEach, describe, expect, mock, test } from "bun:test";
import { renderToStaticMarkup } from "react-dom/server";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { NextIntlClientProvider } from "next-intl";
import { ApiError } from "@oba/shared/api/axios";
import type { ApiResponse } from "@oba/shared/schema";
import en from "@/locales/en.json";
import type { AssetListResponse, AssetReviewRequest, DiscoverySourceResponse } from "../schemas";
import { assetPickerParams } from "../lib/asset-inventory";

// The review and sync go through stand-ins for the API and the toasts are
// recorded; the hooks, the query cache and the messages are real.
type Toast = {
  kind: "success" | "warning" | "error";
  message: string;
  action?: { label: string; onClick: () => void };
};

let toasts: Toast[];
let reviewed: AssetReviewRequest[];
let reviewAnswer: () => Promise<ApiResponse<AssetListResponse[]>>;
let syncAnswer: () => Promise<ApiResponse<DiscoverySourceResponse[]>>;

const actualApi = { ...(await import("../api")) };
const actualSonner = { ...(await import("sonner")) };

mock.module("../api", () => ({
  ...actualApi,
  reviewAssets: (data: AssetReviewRequest) => {
    reviewed.push(data);
    return reviewAnswer();
  },
  syncDiscovery: () => syncAnswer(),
}));
mock.module("sonner", () => ({
  ...actualSonner,
  toast: {
    ...actualSonner.toast,
    success: (message: string) => toasts.push({ kind: "success", message }),
    warning: (message: string) => toasts.push({ kind: "warning", message }),
    error: (message: string, options?: { action?: Toast["action"] }) =>
      toasts.push({ kind: "error", message, action: options?.action }),
  },
}));
afterAll(() => {
  mock.module("../api", () => actualApi);
  mock.module("sonner", () => actualSonner);
});

const {
  DISCOVERY_KEYS,
  NEW_FIND_COUNT_PARAMS,
  useNewFindCount,
  useReviewAssets,
  useSyncDiscovery,
} = await import("./use-discovery");
const { ASSET_KEYS } = await import("./query-keys");

const messages = en.compliance.assets;
const ok = <T,>(data: T): ApiResponse<T> => ({ success: true, message: "ok", data });

function source(overrides: Partial<DiscoverySourceResponse> = {}): DiscoverySourceResponse {
  return {
    source: "AZURE",
    lastRunAt: "2026-12-07T05:00:12Z",
    lastSucceededAt: "2026-12-07T05:00:00Z",
    lastError: null,
    running: false,
    newCount: 4,
    missingCount: 0,
    ...overrides,
  };
}

const request: AssetReviewRequest = {
  assets: [{ assetId: "a-1", version: 2 }],
  discoveryStatus: "IGNORED",
  ownerRole: null,
  confidentiality: null,
  integrity: null,
  availability: null,
  partOfAssetId: null,
  reviewNote: "sandbox",
};

function newCache(): QueryClient {
  return new QueryClient({
    defaultOptions: { queries: { retry: false }, mutations: { retry: false } },
  });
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

/** A refusal as the API client builds it, with the response headers in its cause. */
function refusal(status: number, code: string, headers: Record<string, string> = {}) {
  return new ApiError("refused", { status, code, cause: { response: { status, headers } } });
}

const pickerParams = assetPickerParams("");

beforeEach(() => {
  toasts = [];
  reviewed = [];
  reviewAnswer = async () => ok([]);
  syncAnswer = async () => ok([source()]);
});

describe("useReviewAssets", () => {
  test("a stale review shows the stale toast with Reload and refetches the asset lists", async () => {
    const queryClient = newCache();
    queryClient.setQueryData(ASSET_KEYS.list(pickerParams), ok([]));
    reviewAnswer = async () => {
      throw refusal(409, "KAZ_STA_032");
    };

    await expect(renderHook(queryClient, useReviewAssets).mutateAsync(request)).rejects.toThrow();

    expect(reviewed).toEqual([request]);
    expect(toasts).toHaveLength(1);
    expect(toasts[0]?.message).toBe(messages.review.errors.stale);
    expect(toasts[0]?.action?.label).toBe(en.compliance.toast.reload);
    expect(queryClient.getQueryState(ASSET_KEYS.list(pickerParams))?.isInvalidated).toBe(true);
  });

  test("a known refusal is named in the app's words", async () => {
    reviewAnswer = async () => {
      throw refusal(409, "KAZ_STA_028");
    };
    await expect(renderHook(newCache(), useReviewAssets).mutateAsync(request)).rejects.toThrow();
    expect(toasts.map((toast) => toast.message)).toEqual([messages.review.errors.hasRisks]);
  });
});

describe("useNewFindCount", () => {
  test("asks for one new find and counts them all from the page total", () => {
    expect(NEW_FIND_COUNT_PARAMS).toMatchObject({ page: 1, amount: 1, discoveryStatus: "NEW" });
    const queryClient = newCache();
    queryClient.setQueryData(ASSET_KEYS.list(NEW_FIND_COUNT_PARAMS), {
      ...ok([]),
      pagination: {
        totalElements: 7,
        totalPages: 7,
        currentPage: 1,
        pageSize: 1,
        first: true,
        last: false,
        empty: false,
      },
    });
    expect(renderHook(queryClient, useNewFindCount).count).toBe(7);
  });

  test("counts none while the total is unknown", () => {
    expect(renderHook(newCache(), useNewFindCount).count).toBe(0);
  });
});

describe("useSyncDiscovery", () => {
  test("the answer replaces the cached source states", async () => {
    const queryClient = newCache();
    queryClient.setQueryData(DISCOVERY_KEYS.sources(), ok([source({ newCount: 0 })]));
    await renderHook(queryClient, useSyncDiscovery).mutateAsync();

    expect(
      queryClient.getQueryData<ApiResponse<DiscoverySourceResponse[]>>(DISCOVERY_KEYS.sources())
        ?.data
    ).toEqual([source()]);
    expect(toasts).toEqual([{ kind: "success", message: messages.discovery.toast.synced }]);
  });

  test("a source that failed turns the toast into a warning", async () => {
    syncAnswer = async () => ok([source({ lastError: "AZR_UPS_006" })]);
    await renderHook(newCache(), useSyncDiscovery).mutateAsync();
    expect(toasts.map((toast) => toast.kind)).toEqual(["warning"]);
  });

  test("a 429 says when to try again, from Retry-After", async () => {
    syncAnswer = async () => {
      throw refusal(429, "GEN_API_004", { "retry-after": "185" });
    };
    await expect(renderHook(newCache(), useSyncDiscovery).mutateAsync()).rejects.toThrow();
    expect(toasts).toEqual([
      {
        kind: "error",
        message: "Every source synced a few minutes ago. Try again in 4 minutes.",
      },
    ]);
  });

  test("a 429 without a readable header still says to wait", async () => {
    syncAnswer = async () => {
      throw refusal(429, "GEN_API_004");
    };
    await expect(renderHook(newCache(), useSyncDiscovery).mutateAsync()).rejects.toThrow();
    expect(toasts.map((toast) => toast.message)).toEqual([messages.discovery.errors.cooldown]);
  });
});
