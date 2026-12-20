import { afterAll, beforeEach, describe, expect, mock, test } from "bun:test";

// The Apple connection endpoints carry no organization in the path. The client
// is replaced by a recorder, so the test reads which organization each call
// names and what the token upload sends.
type Call = {
  method: string;
  url: string;
  body?: unknown;
  config?: { headers?: Record<string, string> };
};

const calls: Call[] = [];
let reply: { data: unknown } = { data: { success: true, data: null } };

const actualClient = { ...(await import("@/lib/api/client")) };

mock.module("@/lib/api/client", () => ({
  ...actualClient,
  api: {
    get: async (url: string, config?: Call["config"]) => {
      calls.push({ method: "GET", url, config });
      return reply;
    },
    post: async (url: string, body: unknown, config?: Call["config"]) => {
      calls.push({ method: "POST", url, body, config });
      return reply;
    },
    put: async (url: string, body: unknown, config?: Call["config"]) => {
      calls.push({ method: "PUT", url, body, config });
      return reply;
    },
  },
}));

afterAll(() => {
  mock.module("@/lib/api/client", () => actualClient);
});

const api = await import("./index");

const ORG = "org-viewed";

beforeEach(() => {
  calls.length = 0;
  reply = { data: { success: true, data: null } };
});

describe("Apple connection API", () => {
  test("every call names the viewed organization in X-Organization-ID", async () => {
    await api.listAppleConnections(ORG);
    await api.createAppleConnection(ORG);

    expect(calls.map((call) => [call.method, call.url])).toEqual([
      ["GET", "/apple/connections"],
      ["POST", "/apple/connections"],
    ]);
    expect(calls.every((call) => call.config?.headers?.["X-Organization-ID"] === ORG)).toBe(true);
  });

  test("create sends no body", async () => {
    await api.createAppleConnection(ORG);

    expect(calls[0]?.body).toBeUndefined();
  });
});
