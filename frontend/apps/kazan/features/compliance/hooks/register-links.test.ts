import { afterAll, beforeEach, describe, expect, mock, test } from "bun:test";
import type {
  EvidenceCreateRequest,
  EvidenceDetailResponse,
  RiskCreateRequest,
  RiskDetailResponse,
} from "../schemas";

// The client is replaced by a recorder whose answer moves the version on by
// one, as the server does after every write, so the test sees which version
// the link update is based on.
type Body = { version: number; [field: string]: unknown };
type Call = { url: string; body: Body };

const calls: Call[] = [];
let refusal: Error | null = null;

const actualClient = { ...(await import("@/lib/api/client")) };

mock.module("@/lib/api/client", () => ({
  ...actualClient,
  api: {
    put: async (url: string, body: Body) => {
      calls.push({ url, body });
      if (refusal) throw refusal;
      return { data: { success: true, data: { ...saved, version: body.version + 1 } } };
    },
  },
}));

afterAll(() => {
  mock.module("@/lib/api/client", () => actualClient);
});

const { linkRisk } = await import("./use-risks");
const { linkControls } = await import("./use-evidence");

// Only the id and the version matter to the link steps.
const saved = { id: "item-1", version: 0 };

const riskData: RiskCreateRequest = {
  title: "Leaked deploy key",
  category: null,
  description: null,
  ownerId: "0b6d2f4e-1c3a-4e5b-8f9a-1d2c3b4a5e6f",
  likelihood: 2,
  impact: 3,
  treatment: "REDUCTION",
  treatmentPlan: null,
  residualLevel: null,
  status: "OPEN",
  approval: "DRAFT",
  approvedOn: null,
  approvedBy: null,
  acceptanceJustification: null,
  assetIds: ["a-1"],
};

const evidenceData: EvidenceCreateRequest = {
  title: "Backup report",
  description: null,
  type: "FILE",
  pullRequestId: null,
  ticketId: null,
  backupRunId: null,
  collectedAt: "2026-12-01",
  validUntil: null,
};

beforeEach(() => {
  calls.length = 0;
  refusal = null;
});

describe("link steps", () => {
  test("a risk sends its links in one update based on the version the create answered", async () => {
    const result = await linkRisk(saved as RiskDetailResponse, riskData, {
      controlIds: ["c-1"],
      vulnerabilityIds: [],
    });
    expect(calls).toEqual([
      {
        url: "/kazan/compliance/risks/item-1",
        body: { ...riskData, controlIds: ["c-1"], vulnerabilityIds: [], version: 0 },
      },
    ]);
    expect(result).toEqual({
      risk: { ...saved, version: 1 } as RiskDetailResponse,
      linkError: null,
    });
  });

  test("a risk without links writes nothing after the create", async () => {
    const result = await linkRisk(saved as RiskDetailResponse, riskData, {
      controlIds: [],
      vulnerabilityIds: [],
    });
    expect(calls).toEqual([]);
    expect(result.risk).toBe(saved as RiskDetailResponse);
  });

  test("a refused link update keeps the created risk and reports the refusal", async () => {
    refusal = new Error("refused");
    const result = await linkRisk(saved as RiskDetailResponse, riskData, {
      controlIds: [],
      vulnerabilityIds: ["v-1"],
    });
    expect(result.risk).toBe(saved as RiskDetailResponse);
    expect(result.linkError).toBe(refusal);
  });

  test("evidence sends its controls in one update based on the version the create answered", async () => {
    const result = await linkControls(saved as EvidenceDetailResponse, evidenceData, ["c-1"]);
    expect(calls).toEqual([
      {
        url: "/kazan/compliance/evidence/item-1",
        body: { ...evidenceData, controlIds: ["c-1"], version: 0 },
      },
    ]);
    expect(result.evidence.version).toBe(1);
  });

  test("evidence without controls writes nothing after the create", async () => {
    const result = await linkControls(saved as EvidenceDetailResponse, evidenceData, []);
    expect(calls).toEqual([]);
    expect(result.linkError).toBeNull();
  });
});
