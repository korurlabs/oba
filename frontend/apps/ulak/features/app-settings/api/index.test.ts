import { afterAll, beforeEach, describe, expect, mock, test } from "bun:test";

// The client is replaced by a recorder, so the test reads which URL, body and
// headers each call carries.
type Call = { method: string; url: string; body?: unknown; config?: unknown };

const calls: Call[] = [];
const reply = { data: { success: true, data: [{ kind: "VULNERABILITY", prefix: "KSE" }] } };

const actualClient = { ...(await import("@/lib/api/client")) };

mock.module("@/lib/api/client", () => ({
  ...actualClient,
  api: {
    get: async (url: string, config?: unknown) => {
      calls.push({ method: "GET", url, config });
      return reply;
    },
    put: async (url: string, body: unknown, config?: unknown) => {
      calls.push({ method: "PUT", url, body, config });
      return reply;
    },
  },
}));

afterAll(() => {
  mock.module("@/lib/api/client", () => actualClient);
});

const { getKeyPrefixes, updateKeyPrefixes } = await import("./index");

beforeEach(() => {
  calls.length = 0;
});

describe("key prefixes API", () => {
  test("reads the prefixes of the organization named in the path", async () => {
    const response = await getKeyPrefixes("org-viewed");
    expect(calls).toEqual([
      { method: "GET", url: "/organizations/org-viewed/key-sequences", config: undefined },
    ]);
    expect(response.data).toEqual([{ kind: "VULNERABILITY", prefix: "KSE" }]);
  });

  test("puts the given prefixes to the same path", async () => {
    await updateKeyPrefixes("org-viewed", { prefixes: [{ kind: "POLICY", prefix: "POL" }] });
    expect(calls).toEqual([
      {
        method: "PUT",
        url: "/organizations/org-viewed/key-sequences",
        body: { prefixes: [{ kind: "POLICY", prefix: "POL" }] },
        config: undefined,
      },
    ]);
  });
});
