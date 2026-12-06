import { afterAll, beforeEach, describe, expect, mock, test } from "bun:test";

// The client is replaced by a recorder, so the test reads the path, the
// query and the body of each call of the asset, risk and evidence API.
type Call = {
  method: string;
  url: string;
  body?: unknown;
  config?: { params?: Record<string, unknown> };
};

const calls: Call[] = [];
const reply = { data: { success: true, data: null } };

const actualClient = { ...(await import("@/lib/api/client")) };

mock.module("@/lib/api/client", () => ({
  ...actualClient,
  api: {
    get: async (url: string, config?: Call["config"]) => {
      calls.push({ method: "GET", url, config });
      return reply;
    },
    post: async (url: string, body?: unknown) => {
      calls.push({ method: "POST", url, body });
      return reply;
    },
    put: async (url: string, body?: unknown) => {
      calls.push({ method: "PUT", url, body });
      return reply;
    },
    delete: async (url: string) => {
      calls.push({ method: "DELETE", url });
      return reply;
    },
  },
}));

afterAll(() => {
  mock.module("@/lib/api/client", () => actualClient);
});

const api = await import("./index");

beforeEach(() => {
  calls.length = 0;
});

describe("register API", () => {
  test("sends the list filters and sort as query parameters, leaving empty ones out", async () => {
    await api.listAssets({ search: "vault", sortBy: "key", sortDirection: "asc" });
    await api.listRisks({ assetId: "a-1", search: "", sortBy: "score", sortDirection: "desc" });
    await api.listEvidence({ type: "TICKET", sortBy: "collectedAt", sortDirection: "desc" });
    expect(calls.map((call) => [call.method, call.url, call.config?.params])).toEqual([
      ["GET", "/kazan/compliance/assets", { search: "vault", sortBy: "key", sortDirection: "asc" }],
      [
        "GET",
        "/kazan/compliance/risks",
        { assetId: "a-1", sortBy: "score", sortDirection: "desc" },
      ],
      [
        "GET",
        "/kazan/compliance/evidence",
        { type: "TICKET", sortBy: "collectedAt", sortDirection: "desc" },
      ],
    ]);
  });

  test("writes and deletes each item on its own path", async () => {
    await api.deleteAsset("a-1");
    await api.deleteRisk("r-1");
    await api.deleteEvidence("e-1");
    expect(calls.map((call) => [call.method, call.url])).toEqual([
      ["DELETE", "/kazan/compliance/assets/a-1"],
      ["DELETE", "/kazan/compliance/risks/r-1"],
      ["DELETE", "/kazan/compliance/evidence/e-1"],
    ]);
  });

  test("puts each link list on its own endpoint", async () => {
    const requirements = { frameworkKey: "ISO27001:2022", requirementIds: ["q-1"] };
    await api.setRiskRequirements("r-1", requirements);
    await api.setRiskVulnerabilities("r-1", { vulnerabilityIds: ["v-1"] });
    await api.setEvidenceControls("e-1", { controlIds: [] });
    expect(calls).toEqual([
      { method: "PUT", url: "/kazan/compliance/risks/r-1/requirements", body: requirements },
      {
        method: "PUT",
        url: "/kazan/compliance/risks/r-1/vulnerabilities",
        body: { vulnerabilityIds: ["v-1"] },
      },
      { method: "PUT", url: "/kazan/compliance/evidence/e-1/controls", body: { controlIds: [] } },
    ]);
  });
});
