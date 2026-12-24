import { afterAll, afterEach, beforeEach, describe, expect, mock, spyOn, test } from "bun:test";
import { QueryClient } from "@tanstack/react-query";
import { ApiError } from "@oba/shared/api/axios";

// Only the HTTP client is a stand-in, so the request, its organization header
// and the cache key come from the real inbox feature.
type Answer = { success: boolean; message?: string; data?: unknown; pagination?: unknown };

let requests: { url: string; config: unknown }[];
let answer: () => Promise<Answer>;
let logged: ReturnType<typeof spyOn<Console, "error">>;

// A copy, not the namespace: mock.module rewrites a loaded module in place.
const actualClient = { ...(await import("@oba/shared/api/client")) };

mock.module("@oba/shared/api/client", () => ({
  ...actualClient,
  api: {
    get: async (url: string, config: unknown) => {
      requests.push({ url, config });
      return { data: await answer() };
    },
  },
}));

afterAll(() => {
  mock.module("@oba/shared/api/client", () => actualClient);
});

const { INBOX_KEYS } = await import("@oba/shared/features/inbox");
const { prefetchInboxNotifications } = await import("./prefetch");

const ORG = "org-1";
const QUERY = { page: 2, amount: 25, unread: true };

let client: QueryClient;

beforeEach(() => {
  requests = [];
  client = new QueryClient();
  logged = spyOn(console, "error").mockImplementation(() => undefined);
});

afterEach(() => {
  logged.mockRestore();
});

/** A value and everything reachable from it, including properties that do not enumerate. */
function valuesWithin(value: unknown, seen = new Set<unknown>()): unknown[] {
  if (seen.has(value)) return [];
  seen.add(value);
  if (typeof value !== "object" || value === null) return [value];
  const held = Object.getOwnPropertyNames(value).map(
    (name) => (value as Record<string, unknown>)[name]
  );
  return [value, ...held.flatMap((entry) => valuesWithin(entry, seen))];
}

describe("prefetchInboxNotifications", () => {
  test("caches the whole answer under the key the list reads", async () => {
    const page = {
      success: true,
      data: [],
      pagination: { currentPage: 2, totalPages: 3, totalElements: 60 },
    };
    answer = async () => page;

    await prefetchInboxNotifications(client, ORG, QUERY);

    expect(requests).toEqual([
      {
        url: "/inbox/notifications",
        config: { headers: { "X-Organization-ID": ORG }, params: QUERY },
      },
    ]);
    expect(client.getQueryData<unknown>(INBOX_KEYS.list(ORG, QUERY))).toEqual(page);
    expect(logged).not.toHaveBeenCalled();
  });

  test("an answer without data is logged and not cached", async () => {
    answer = async () => ({ success: false, message: "The inbox is not available." });

    await prefetchInboxNotifications(client, ORG, QUERY);

    expect(client.getQueryCache().getAll()).toEqual([]);
    expect(logged).toHaveBeenCalledTimes(1);
    expect(logged.mock.calls[0]).toContain("The inbox is not available.");
  });

  test("a failed request caches nothing and logs neither the error object nor its token", async () => {
    const cause = { config: { headers: { Authorization: "Bearer secret-token" } } };
    answer = async () => {
      throw new ApiError("The server refused.", { status: 403, code: "INB_001", cause });
    };

    await prefetchInboxNotifications(client, ORG, QUERY);

    expect(client.getQueryCache().getAll()).toEqual([]);
    expect(logged).toHaveBeenCalledTimes(1);
    const values = valuesWithin(logged.mock.calls[0]);
    expect(values).toContain("ApiError: The server refused.");
    expect(values.filter((value) => value instanceof Error || value === cause)).toEqual([]);
    expect(values.filter((value) => String(value).includes("secret-token"))).toEqual([]);
  });
});
