import { describe, expect, test } from "bun:test";
import {
  assetFormDefaults,
  assetFormToRequest,
  assetFormToUpdateRequest,
  assetRetireDefaults,
  evidenceFormDefaults,
  evidenceFormToRequest,
  evidenceFormToUpdateRequest,
  riskFormDefaults,
  riskFormToRequest,
  riskFormToUpdateRequest,
} from "../lib/register-forms";
import { pullRequestIdFromInput } from "../lib/evidence-source";
import { makeAsset } from "../testing/make-asset";
import {
  createAssetFormSchema,
  createEvidenceFormSchema,
  createRiskFormSchema,
  CREATABLE_EVIDENCE_TYPES,
  EVIDENCE_TYPES,
  evidenceListResponseSchema,
  isEvidenceEditable,
  assetCreateRequestSchema,
  assetUpdateRequestSchema,
  evidenceUpdateRequestSchema,
  riskCreateRequestSchema,
  riskUpdateRequestSchema,
  RISK_LINKS_MAX,
  type EvidenceDetailResponse,
  type RiskFormInput,
} from ".";

const t = (key: string) => key;
const TODAY = "2026-12-06";
const OWNER_ID = "0b6d2f4e-1c3a-4e5b-8f9a-1d2c3b4a5e6f";
const SUPPLIER_ID = "3c4d5e6f-7a8b-4c9d-8e0f-1a2b3c4d5e6f";

function riskForm(overrides: Partial<RiskFormInput> = {}): RiskFormInput {
  return {
    ...riskFormDefaults(),
    ownerId: OWNER_ID,
    assetIds: ["asset-1"],
    title: "Leaked deploy key",
    ...overrides,
  };
}

function issuesOf(result: {
  success: boolean;
  error?: { issues: { path: PropertyKey[]; message: string }[] };
}) {
  return (result.error?.issues ?? []).map((issue) => `${issue.path.join(".")}:${issue.message}`);
}

describe("risk form", () => {
  const schema = createRiskFormSchema(t);

  test("accepts a risk on one asset", () => {
    expect(schema.safeParse(riskForm()).success).toBe(true);
  });

  test("requires at least one asset", () => {
    const result = schema.safeParse(riskForm({ assetIds: [] }));
    expect(result.success).toBe(false);
    expect(issuesOf(result)).toContain("assetIds:risks.errors.assetRequired");
  });

  test("the request refuses a risk without assets as well", () => {
    const request = riskFormToRequest(schema.parse(riskForm()));
    expect(riskCreateRequestSchema.safeParse(request).success).toBe(true);
    expect(riskCreateRequestSchema.safeParse({ ...request, assetIds: [] }).success).toBe(false);
  });

  test("rates likelihood and impact from 1 to 5", () => {
    expect(schema.safeParse(riskForm({ likelihood: "0" })).success).toBe(false);
    expect(schema.safeParse(riskForm({ impact: "6" })).success).toBe(false);
    const parsed = schema.parse(riskForm({ likelihood: "4", impact: "5" }));
    expect(parsed.likelihood).toBe(4);
    expect(parsed.impact).toBe(5);
  });

  test("the request carries no approval, which only the risk owner gives", () => {
    const request = riskFormToRequest(schema.parse(riskForm()));
    expect(request).not.toHaveProperty("approval");
    expect(request).not.toHaveProperty("approvedOn");
    expect(request).not.toHaveProperty("approvedBy");
  });

  test("acceptance needs a justification, which is kept when the treatment changes", () => {
    const result = schema.safeParse(riskForm({ treatment: "ACCEPTANCE" }));
    expect(issuesOf(result)).toContain(
      "acceptanceJustification:risks.errors.justificationRequired"
    );
    const reduced = riskFormToRequest(
      schema.parse(riskForm({ treatment: "REDUCTION", acceptanceJustification: "Board call" }))
    );
    expect(reduced.acceptanceJustification).toBe("Board call");
  });

  test("a new risk starts without an owner, and the owner is required", () => {
    expect(riskFormDefaults().ownerId).toBe("");
    expect(issuesOf(schema.safeParse(riskForm({ ownerId: "" })))).toContain(
      "ownerId:risks.errors.ownerRequired"
    );
  });

  test("the body names the owner by user id, which the request requires", () => {
    const request = riskFormToRequest(schema.parse(riskForm()));
    expect(request.ownerId).toBe(OWNER_ID);
    expect(Object.keys(request)).not.toContain("ownerRole");
    expect(riskCreateRequestSchema.safeParse({ ...request, ownerId: "CISO" }).success).toBe(false);
  });

  test("the body carries the assets; control and vulnerability links go in the update", () => {
    const request = riskFormToRequest(
      schema.parse(riskForm({ controlIds: ["c-1"], vulnerabilityIds: ["v-1"] }))
    );
    expect(request.assetIds).toEqual(["asset-1"]);
    expect(Object.keys(request)).not.toContain("vulnerabilityIds");
    expect(Object.keys(request)).not.toContain("controlIds");
  });

  test("blank texts are sent as null", () => {
    const request = riskFormToRequest(schema.parse(riskForm({ category: "  " })));
    expect(request.category).toBeNull();
    expect(request.description).toBeNull();
    expect(request.treatmentPlan).toBeNull();
  });

  test("an edit sends the chosen controls and caps them at the link limit", () => {
    const values = schema.parse(riskForm({ controlIds: ["c-1", "c-2"] }));
    expect(riskFormToUpdateRequest(values, 2).controlIds).toEqual(["c-1", "c-2"]);
    const tooMany = Array.from({ length: RISK_LINKS_MAX + 1 }, (_, index) => `c-${index}`);
    expect(issuesOf(schema.safeParse(riskForm({ controlIds: tooMany })))).toContain(
      "controlIds:risks.errors.tooManyLinks"
    );
  });
});

describe("asset form", () => {
  const schema = createAssetFormSchema(t);
  const base = { ...assetFormDefaults(), name: "GitHub organization", ownerId: OWNER_ID };

  test("accepts an active asset", () => {
    expect(schema.safeParse(base).success).toBe(true);
  });

  test("a retired asset needs a reason, an active one sends none", () => {
    const result = schema.safeParse({ ...base, status: "RETIRED" });
    expect(issuesOf(result)).toContain("retirementReason:assets.errors.retirementReasonRequired");
    const active = assetFormToRequest(schema.parse({ ...base, retirementReason: "left over" }));
    expect(active.retirementReason).toBeNull();
  });

  test("the retire defaults keep the asset and set it to retired with the reason left to add", () => {
    const asset = makeAsset();
    const values = assetRetireDefaults(asset);
    expect(values).toEqual({ ...assetFormDefaults(asset), status: "RETIRED" });
    expect(issuesOf(schema.safeParse(values))).toContain(
      "retirementReason:assets.errors.retirementReasonRequired"
    );
  });

  test("requires a name and an owner", () => {
    expect(assetFormDefaults().ownerId).toBe("");
    const result = schema.safeParse({ ...base, name: " ", ownerId: "" });
    expect(issuesOf(result)).toEqual(
      expect.arrayContaining([
        "name:assets.errors.nameRequired",
        "ownerId:assets.errors.ownerRequired",
      ])
    );
  });

  test("an edit starts from the saved owner, and an asset without one starts empty", () => {
    const asset = makeAsset();
    expect(assetFormDefaults(asset).ownerId).toBe(asset.owner?.id ?? "missing");
    expect(assetFormDefaults(makeAsset({ owner: null, ownerPositions: [] })).ownerId).toBe("");
  });

  test("the body names the owner by user id, which the request requires", () => {
    const request = assetFormToRequest(schema.parse(base));
    expect(request.ownerId).toBe(OWNER_ID);
    expect(Object.keys(request)).not.toContain("ownerRole");
    expect(assetCreateRequestSchema.safeParse({ ...request, ownerId: "CISO" }).success).toBe(false);
  });

  test("no supplier is sent as null, a chosen one by its relation id", () => {
    expect(assetFormDefaults().supplierId).toBe("");
    expect(assetFormToRequest(schema.parse(base)).supplierId).toBeNull();
    const supplied = assetFormToRequest(schema.parse({ ...base, supplierId: SUPPLIER_ID }));
    expect(supplied.supplierId).toBe(SUPPLIER_ID);
    expect(assetCreateRequestSchema.safeParse(supplied).success).toBe(true);
  });

  test("an edit starts from the saved supplier and sends it back, so a save keeps it", () => {
    const asset = makeAsset({ supplier: { id: SUPPLIER_ID, name: "Microsoft" } });
    const values = assetFormDefaults(asset);
    expect(values.supplierId).toBe(SUPPLIER_ID);
    const request = assetFormToUpdateRequest(schema.parse(values), asset.version);
    expect(request.supplierId).toBe(SUPPLIER_ID);
    expect(assetFormDefaults(makeAsset()).supplierId).toBe("");
  });
});

describe("evidence form", () => {
  const createSchema = createEvidenceFormSchema(t, { requireStagedFiles: true });
  const editSchema = createEvidenceFormSchema(t, { requireStagedFiles: false });
  const base = { ...evidenceFormDefaults(), title: "Logs outside the cluster", collectedAt: TODAY };
  const prId = "5f0c6a2e-3b1d-4c7e-9a8b-0123456789ab";

  test("a pull request evidence takes a pasted Kazan link and sends only its id", () => {
    const values = createSchema.parse({
      ...base,
      type: "PULL_REQUEST",
      pullRequest: `https://kazan.example/chats/pull-requests/${prId}/edit`,
      ticketId: "ticket-1",
    });
    const request = evidenceFormToRequest(values);
    expect(request.pullRequestId).toBe(prId);
    expect(request.ticketId).toBeNull();
    expect(request.backupRunId).toBeNull();
  });

  test("the body leaves the controls to their own endpoint", () => {
    const values = createSchema.parse({
      ...base,
      type: "TICKET",
      ticketId: "t-1",
      controlIds: ["c-1"],
    });
    expect(Object.keys(evidenceFormToRequest(values))).not.toContain("controlIds");
  });

  test("the source of the chosen type is required", () => {
    expect(issuesOf(createSchema.safeParse({ ...base, type: "PULL_REQUEST" }))).toContain(
      "pullRequest:evidence.errors.pullRequestRequired"
    );
    expect(issuesOf(createSchema.safeParse({ ...base, type: "TICKET" }))).toContain(
      "ticketId:evidence.errors.ticketRequired"
    );
    expect(issuesOf(createSchema.safeParse({ ...base, type: "DRILL" }))).toContain(
      "ticketId:evidence.errors.drillTicketRequired"
    );
    expect(issuesOf(createSchema.safeParse({ ...base, type: "BACKUP_RUN" }))).toContain(
      "backupRunId:evidence.errors.backupRunRequired"
    );
  });

  test("a drill evidence cites its drill ticket through the ticket id, like a ticket", () => {
    const values = createSchema.parse({
      ...base,
      type: "DRILL",
      pullRequest: prId,
      ticketId: "drill-1",
      backupRunId: "run-1",
    });
    const request = evidenceFormToRequest(values);
    expect(request.type).toBe("DRILL");
    expect(request.ticketId).toBe("drill-1");
    expect(request.pullRequestId).toBeNull();
    expect(request.backupRunId).toBeNull();
  });

  test("a stored drill evidence fills the ticket field", () => {
    const stored: EvidenceDetailResponse = {
      id: "e-1",
      title: "Restore drill done",
      key: "KEVD-01",
      number: 1,
      description: null,
      type: "DRILL",
      pullRequestId: null,
      pullRequestTitle: null,
      pullRequestNumber: null,
      pullRequestRepository: null,
      ticketId: "drill-1",
      ticketKey: "OPS-7",
      ticketTitle: "Restore drill",
      backupRunId: null,
      backupRunName: null,
      backupRunCompletedAt: null,
      collectedById: null,
      collectedByFirstName: null,
      collectedByLastName: null,
      validUntil: null,
      controls: [],
      controlIds: [],
      version: 0,
      collectedAt: TODAY,
      updatedById: null,
      updatedByFirstName: null,
      updatedByLastName: null,
      createdAt: "2026-12-06T10:00:00Z",
      updatedAt: "2026-12-06T10:00:00Z",
    };
    const values = evidenceFormDefaults(stored);
    expect(values.type).toBe("DRILL");
    expect(values.ticketId).toBe("drill-1");
  });

  test("a new file evidence needs a staged file; an existing one uploads at once", () => {
    expect(issuesOf(createSchema.safeParse({ ...base, type: "FILE" }))).toContain(
      "stagedFileCount:evidence.errors.fileRequired"
    );
    expect(createSchema.safeParse({ ...base, type: "FILE", stagedFileCount: 1 }).success).toBe(
      true
    );
    expect(editSchema.safeParse({ ...base, type: "FILE" }).success).toBe(true);
  });

  test("valid until may not lie before the collection date", () => {
    const result = createSchema.safeParse({
      ...base,
      type: "TICKET",
      ticketId: "ticket-1",
      validUntil: "2026-12-01",
    });
    expect(issuesOf(result)).toContain("validUntil:evidence.errors.validUntilBeforeCollected");
  });

  test("pullRequestIdFromInput finds the id in a link or alone", () => {
    expect(pullRequestIdFromInput(prId.toUpperCase())).toBe(prId);
    expect(pullRequestIdFromInput("not a link")).toBeNull();
    expect(pullRequestIdFromInput(`https://kazan.example/pull-requests/${prId}`)).toBe(prId);
  });

  test("device evidence is listed and filtered but never offered or accepted by the form", () => {
    expect(EVIDENCE_TYPES).toContain("DEVICE_POSTURE");
    expect(CREATABLE_EVIDENCE_TYPES).not.toContain("DEVICE_POSTURE");
    expect(isEvidenceEditable("DEVICE_POSTURE")).toBe(false);
    expect(isEvidenceEditable("FILE")).toBe(true);
    expect(issuesOf(createSchema.safeParse({ ...base, type: "DEVICE_POSTURE" }))).toContain(
      "type:evidence.errors.systemType"
    );
  });

  test("a device evidence row from the server parses", () => {
    const row = evidenceListResponseSchema.safeParse({
      id: "e-9",
      key: "KEVD-09",
      number: 9,
      title: "MacBook C02X passed 6 of 6 device rules",
      description: null,
      type: "DEVICE_POSTURE",
      pullRequestId: null,
      pullRequestTitle: null,
      pullRequestNumber: null,
      pullRequestRepository: null,
      ticketId: null,
      ticketKey: null,
      ticketTitle: null,
      backupRunId: null,
      backupRunName: null,
      backupRunCompletedAt: null,
      collectedAt: TODAY,
      collectedById: null,
      collectedByFirstName: null,
      collectedByLastName: null,
      validUntil: null,
      controls: [],
      updatedById: null,
      updatedByFirstName: null,
      updatedByLastName: null,
      createdAt: "2026-12-06T08:30:00Z",
      updatedAt: "2026-12-06T08:30:00Z",
    });
    expect(row.success).toBe(true);
  });

  test("pullRequestIdFromInput refuses a link with a scheme other than http(s)", () => {
    expect(pullRequestIdFromInput(`javascript:alert(1)//${prId}`)).toBeNull();
    expect(pullRequestIdFromInput(`data:text/html,${prId}`)).toBeNull();
  });
});

describe("register version", () => {
  const asset = assetFormToRequest(
    createAssetFormSchema(t).parse({ ...assetFormDefaults(), name: "Vault", ownerId: OWNER_ID })
  );
  const risk = riskFormToRequest(createRiskFormSchema(t).parse(riskForm()));
  const evidence = evidenceFormToRequest(
    createEvidenceFormSchema(t, { requireStagedFiles: false }).parse({
      ...evidenceFormDefaults(),
      title: "Backup report",
      type: "TICKET",
      ticketId: "ticket-1",
      collectedAt: TODAY,
    })
  );

  test("create carries no version", () => {
    expect(asset).not.toHaveProperty("version");
    expect(risk).not.toHaveProperty("version");
    expect(evidence).not.toHaveProperty("version");
  });

  test("an edit keeps version 0 in the body", () => {
    const values = createAssetFormSchema(t).parse({
      ...assetFormDefaults(),
      name: "Vault",
      ownerId: OWNER_ID,
    });
    expect(assetFormToUpdateRequest(values, 0)).toEqual({ ...asset, version: 0 });
    expect(riskFormToUpdateRequest(createRiskFormSchema(t).parse(riskForm()), 0)).toEqual({
      ...risk,
      controlIds: [],
      vulnerabilityIds: [],
      version: 0,
    });
    const evidenceValues = createEvidenceFormSchema(t, { requireStagedFiles: false }).parse({
      ...evidenceFormDefaults(),
      title: "Backup report",
      type: "TICKET",
      ticketId: "ticket-1",
      collectedAt: TODAY,
    });
    expect(evidenceFormToUpdateRequest(evidenceValues, 0)).toEqual({
      ...evidence,
      controlIds: [],
      version: 0,
    });
  });

  test("an edit body without a version, or with null, is refused", () => {
    const bodies = [
      [assetUpdateRequestSchema, asset],
      [riskUpdateRequestSchema, { ...risk, controlIds: [], vulnerabilityIds: [] }],
      [evidenceUpdateRequestSchema, { ...evidence, controlIds: [] }],
    ] as const;
    for (const [schema, body] of bodies) {
      expect(schema.safeParse(body).success).toBe(false);
      expect(schema.safeParse({ ...body, version: null }).success).toBe(false);
      expect(schema.safeParse({ ...body, version: 0 }).success).toBe(true);
    }
  });
});
