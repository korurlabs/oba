import { afterAll, beforeEach, describe, expect, mock, test } from "bun:test";

// The client is replaced by a recorder, so the test reads which URL, body and
// organization header each call carries.
type Call = { method: string; url: string; body?: unknown; headers?: Record<string, string> };

const calls: Call[] = [];
const reply = { data: { success: true, data: { vulnerabilityKeyPrefix: "KSE" } } };

const actualClient = { ...(await import("@/lib/api/client")) };

mock.module("@/lib/api/client", () => ({
  ...actualClient,
  api: {
    get: async (url: string, config?: { headers?: Record<string, string> }) => {
      calls.push({ method: "GET", url, headers: config?.headers });
      return reply;
    },
    put: async (url: string, body: unknown, config?: { headers?: Record<string, string> }) => {
      calls.push({ method: "PUT", url, body, headers: config?.headers });
      return reply;
    },
  },
}));

afterAll(() => {
  mock.module("@/lib/api/client", () => actualClient);
});

const { getComplianceSettings, getKazanSettings, updateComplianceSettings, updateKazanSettings } =
  await import("./index");

beforeEach(() => {
  calls.length = 0;
});

describe("Kazan settings API", () => {
  test("reads the settings of the viewed organization through its header", async () => {
    const response = await getKazanSettings("org-viewed");
    expect(calls).toEqual([
      {
        method: "GET",
        url: "/kazan/vulnerability-settings",
        headers: { "X-Organization-ID": "org-viewed" },
      },
    ]);
    expect(response.data?.vulnerabilityKeyPrefix).toBe("KSE");
  });

  test("puts the prefix with the same header", async () => {
    await updateKazanSettings("org-viewed", { vulnerabilityKeyPrefix: "KSE" });
    expect(calls).toEqual([
      {
        method: "PUT",
        url: "/kazan/vulnerability-settings",
        body: { vulnerabilityKeyPrefix: "KSE" },
        headers: { "X-Organization-ID": "org-viewed" },
      },
    ]);
  });
});

describe("Kazan compliance settings API", () => {
  test("reads the compliance settings of the viewed organization through its header", async () => {
    await getComplianceSettings("org-viewed");
    expect(calls).toEqual([
      {
        method: "GET",
        url: "/kazan/compliance/settings",
        headers: { "X-Organization-ID": "org-viewed" },
      },
    ]);
  });

  test("puts the control key prefix with the same header", async () => {
    await updateComplianceSettings("org-viewed", { controlKeyPrefix: "CTL" });
    expect(calls).toEqual([
      {
        method: "PUT",
        url: "/kazan/compliance/settings",
        body: { controlKeyPrefix: "CTL" },
        headers: { "X-Organization-ID": "org-viewed" },
      },
    ]);
  });
});
