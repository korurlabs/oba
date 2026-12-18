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
    await api.listAssets({
      page: 2,
      amount: 50,
      search: "vault",
      sortBy: "key",
      sortDirection: "asc",
    });
    await api.listRisks({ assetId: "a-1", search: "", sortBy: "score", sortDirection: "desc" });
    await api.listEvidence({ type: "TICKET", sortBy: "collectedAt", sortDirection: "desc" });
    expect(calls.map((call) => [call.method, call.url, call.config?.params])).toEqual([
      [
        "GET",
        "/kazan/compliance/assets",
        { page: 2, amount: 50, search: "vault", sortBy: "key", sortDirection: "asc" },
      ],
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

  test("reads each item by its id on its own detail path", async () => {
    await api.getAsset("a-1");
    await api.getRisk("r-1");
    await api.getEvidence("e-1");
    expect(calls.map((call) => [call.method, call.url])).toEqual([
      ["GET", "/kazan/compliance/assets/a-1"],
      ["GET", "/kazan/compliance/risks/r-1"],
      ["GET", "/kazan/compliance/evidence/e-1"],
    ]);
  });

  test("reads the supplier candidates of the asset forms from their own path", async () => {
    await api.listAssetSupplierCandidates();
    expect(calls.map((call) => [call.method, call.url])).toEqual([
      ["GET", "/kazan/compliance/assets/supplier-candidates"],
    ]);
  });

  test("the paged asset list sends the page and the page size even when empty filters are left out", async () => {
    await api.listAssets({
      page: 1,
      amount: 25,
      search: "",
      sortBy: "updatedAt",
      sortDirection: "desc",
    });
    expect(calls[0]?.config?.params).toEqual({
      page: 1,
      amount: 25,
      sortBy: "updatedAt",
      sortDirection: "desc",
    });
  });

  test("every edit sends its links and the version it was based on, 0 included", async () => {
    const asset = {
      name: "Vault",
      category: "SOFTWARE" as const,
      ownerId: "0b6d2f4e-1c3a-4e5b-8f9a-1d2c3b4a5e6f",
      supplierId: null,
      location: null,
      confidentiality: "LOW" as const,
      integrity: "LOW" as const,
      availability: "LOW" as const,
      description: null,
      status: null,
      retirementReason: null,
      version: 0,
    };
    const risk = {
      title: "Leaked deploy key",
      category: null,
      description: null,
      ownerId: "0b6d2f4e-1c3a-4e5b-8f9a-1d2c3b4a5e6f",
      likelihood: 1,
      impact: 1,
      treatment: "REDUCTION" as const,
      treatmentPlan: null,
      residualLevel: null,
      status: "OPEN" as const,
      approval: "DRAFT" as const,
      approvedOn: null,
      approvedBy: null,
      acceptanceJustification: null,
      assetIds: ["a-1"],
      controlIds: ["c-1"],
      vulnerabilityIds: [],
      version: 0,
    };
    const evidence = {
      title: "Backup report",
      description: null,
      type: "FILE" as const,
      pullRequestId: null,
      ticketId: null,
      backupRunId: null,
      collectedAt: "2026-12-01",
      validUntil: null,
      controlIds: ["c-1"],
      version: 0,
    };
    await api.updateAsset("a-1", asset);
    await api.updateRisk("r-1", risk);
    await api.updateEvidence("e-1", evidence);
    expect(calls.map((call) => [call.method, call.url, call.body])).toEqual([
      ["PUT", "/kazan/compliance/assets/a-1", asset],
      ["PUT", "/kazan/compliance/risks/r-1", risk],
      ["PUT", "/kazan/compliance/evidence/e-1", evidence],
    ]);
    for (const call of calls) expect(call.body).toHaveProperty("version", 0);
  });

  test("reviews finds in bulk with each version, and reads and syncs the discovery sources", async () => {
    const review = {
      assets: [
        { assetId: "a-1", version: 3 },
        { assetId: "a-2", version: 0 },
      ],
      discoveryStatus: "IGNORED" as const,
      ownerId: null,
      confidentiality: null,
      integrity: null,
      availability: null,
      partOfAssetId: null,
      reviewNote: "dev sandbox",
    };
    await api.reviewAssets(review);
    await api.listDiscoverySources();
    await api.syncDiscovery();
    expect(calls.map((call) => [call.method, call.url, call.body])).toEqual([
      ["PUT", "/kazan/compliance/assets/review", review],
      ["GET", "/kazan/compliance/discovery/sources", undefined],
      ["POST", "/kazan/compliance/discovery/sync", undefined],
    ]);
  });
});
