import { afterAll, beforeEach, describe, expect, mock, test } from "bun:test";

import type { MentionKey, MentionTargetParams } from "../schemas";

// The client is replaced by a recorder, so the test reads which URL, body and
// config each call carries.
type Call = { method: string; url: string; body?: unknown; config?: unknown };

const calls: Call[] = [];
const envelope = { success: true, data: [] };

const actualClient = { ...(await import("../../../api/client")) };

mock.module("../../../api/client", () => ({
  ...actualClient,
  api: {
    get: async (url: string, config?: unknown) => {
      calls.push({ method: "GET", url, config });
      return { data: envelope };
    },
    post: async (url: string, body: unknown, config?: unknown) => {
      calls.push({ method: "POST", url, body, config });
      return { data: envelope };
    },
  },
}));

afterAll(() => {
  mock.module("../../../api/client", () => actualClient);
});

const { listMentionedIn, listMentionTargets, resolveMentions } = await import("./index");

const TICKET: MentionKey = { type: "TICKET", id: "11111111-1111-1111-1111-111111111111" };
const USER: MentionKey = { type: "USER", id: "22222222-2222-2222-2222-222222222222" };
const headers = { "X-Organization-ID": "org-viewed" };

beforeEach(() => {
  calls.length = 0;
});

describe("mentions API", () => {
  test("lists where an item is mentioned for the named organization", async () => {
    expect<unknown>(await listMentionedIn("org-viewed", TICKET)).toBe(envelope);
    expect(calls).toEqual([
      { method: "GET", url: "/mentions/mentioned-in", config: { headers, params: TICKET } },
    ]);
  });

  test("searches targets and repeats the types without brackets", async () => {
    const params: MentionTargetParams = { search: "plan", types: ["USER", "TICKET"], amount: 5 };

    expect<unknown>(await listMentionTargets("org-viewed", params)).toBe(envelope);
    expect(calls).toEqual([
      {
        method: "GET",
        url: "/mentions/targets",
        config: { headers, params, paramsSerializer: { indexes: null } },
      },
    ]);
  });

  test("resolves the items in the request body", async () => {
    expect<unknown>(await resolveMentions("org-viewed", [TICKET, USER])).toBe(envelope);
    expect(calls).toEqual([
      {
        method: "POST",
        url: "/mentions/resolve",
        body: { items: [TICKET, USER] },
        config: { headers },
      },
    ]);
  });

  test.each([
    ["listMentionedIn", () => listMentionedIn("", TICKET)],
    ["listMentionTargets", () => listMentionTargets("", { search: "plan" })],
    ["resolveMentions", () => resolveMentions("", [TICKET])],
  ])("%s refuses an empty organization id and sends nothing", async (_name, send) => {
    await expect(send()).rejects.toThrow("organization id");
    expect(calls).toEqual([]);
  });
});
