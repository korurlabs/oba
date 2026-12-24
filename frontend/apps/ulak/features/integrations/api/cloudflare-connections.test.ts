import { afterAll, beforeEach, describe, expect, mock, test } from "bun:test";

// The Cloudflare connection endpoints carry no organization in the path. The
// client is replaced by a recorder, so the test reads which organization each
// call names and what each write sends.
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
    delete: async (url: string, config?: Call["config"]) => {
      calls.push({ method: "DELETE", url, config });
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

describe("Cloudflare connection API", () => {
  test("every call names the viewed organization and its own path", async () => {
    const data = { teamDomain: "korur.cloudflareaccess.com", audTag: "a".repeat(64) };

    await api.listCloudflareConnections(ORG);
    await api.createCloudflareConnection(ORG, data);
    await api.updateCloudflareConnection(ORG, "c-1", { ...data, version: 3 });
    await api.deleteCloudflareConnection(ORG, "c-1");

    expect(calls.map(({ method, url, body }) => ({ method, url, body }))).toEqual([
      { method: "GET", url: "/cloudflare/connections", body: undefined },
      { method: "POST", url: "/cloudflare/connections", body: data },
      { method: "PUT", url: "/cloudflare/connections/c-1", body: { ...data, version: 3 } },
      { method: "DELETE", url: "/cloudflare/connections/c-1", body: undefined },
    ]);
    for (const call of calls) {
      expect(call.config?.headers?.["X-Organization-ID"]).toBe(ORG);
    }
  });

  test("returns the response envelope", async () => {
    const envelope = { success: true, message: "Found", data: [] };
    reply = { data: envelope };

    expect(await api.listCloudflareConnections(ORG)).toEqual(envelope);
  });
});
