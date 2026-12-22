import { afterAll, beforeEach, describe, expect, mock, test } from "bun:test";

import { INBOX_ROUTES } from "../constants/api-routes";

// The client is replaced by a recorder, so the test reads which URL, body and
// config each call carries.
type Call = { method: string; url: string; body?: unknown; config?: unknown };

const calls: Call[] = [];
const envelope = { success: true, data: { unreadCount: 3 } };

const actualClient = { ...(await import("../../../api/client")) };

mock.module("../../../api/client", () => ({
  ...actualClient,
  api: {
    get: async (url: string, config?: unknown) => {
      calls.push({ method: "GET", url, config });
      return { data: envelope };
    },
    put: async (url: string, body: unknown, config?: unknown) => {
      calls.push({ method: "PUT", url, body, config });
      return { data: envelope };
    },
  },
}));

afterAll(() => {
  mock.module("../../../api/client", () => actualClient);
});

const { getInboxUnreadCount, listInboxNotifications, markAllInboxRead, markInboxRead } =
  await import("./index");

const ID = "11111111-1111-1111-1111-111111111111";
const headers = { "X-Organization-ID": "org-viewed" };

beforeEach(() => {
  calls.length = 0;
});

describe("inbox API", () => {
  test("lists for the named organization and sends the filters as parameters", async () => {
    const filters = { page: 2, amount: 20, unread: true, app: "KAZAN" as const };

    expect<unknown>(await listInboxNotifications("org-viewed", filters)).toBe(envelope);
    expect(calls).toEqual([
      { method: "GET", url: "/inbox/notifications", config: { headers, params: filters } },
    ]);
  });

  test("reads the unread count of the named organization", async () => {
    expect<unknown>(await getInboxUnreadCount("org-viewed")).toBe(envelope);
    expect(calls).toEqual([
      { method: "GET", url: "/inbox/notifications/unread-count", config: { headers } },
    ]);
  });

  test("marks one notification as read", async () => {
    expect<unknown>(await markInboxRead("org-viewed", ID)).toBe(envelope);
    expect(calls).toEqual([
      {
        method: "PUT",
        url: `/inbox/notifications/${ID}/read`,
        body: undefined,
        config: { headers },
      },
    ]);
  });

  test("marks all notifications as read", async () => {
    expect<unknown>(await markAllInboxRead("org-viewed")).toBe(envelope);
    expect(calls).toEqual([
      {
        method: "PUT",
        url: "/inbox/notifications/read-all",
        body: undefined,
        config: { headers },
      },
    ]);
  });

  test.each(["..", ".", "", "n-1", `${ID}/../read-all`, `${ID}?all=true`])(
    "refuses to mark the id %p and sends nothing",
    async (id) => {
      await expect(markInboxRead("org-viewed", id)).rejects.toThrow("valid id");
      expect(calls).toEqual([]);
    }
  );

  test.each([
    ["listInboxNotifications", () => listInboxNotifications("", {})],
    ["getInboxUnreadCount", () => getInboxUnreadCount("")],
    ["markInboxRead", () => markInboxRead("", ID)],
    ["markAllInboxRead", () => markAllInboxRead("")],
  ])("%s refuses an empty organization id and sends nothing", async (_name, send) => {
    await expect(send()).rejects.toThrow("organization id");
    expect(calls).toEqual([]);
  });
});

describe("INBOX_ROUTES.read", () => {
  test("encodes an id with a slash, a question mark and a hash as one segment", () => {
    expect(INBOX_ROUTES.read("a/b?c#d")).toBe("/inbox/notifications/a%2Fb%3Fc%23d/read");
  });
});
