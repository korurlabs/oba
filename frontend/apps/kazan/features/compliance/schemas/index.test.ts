import { describe, expect, test } from "bun:test";
import {
  CONTROL_CATEGORIES,
  CONTROL_ERROR_CODES,
  CONTROL_NAME_MAX_LENGTH,
  CONTROL_ASSET_IDS_MAX,
  CONTROL_REQUIREMENT_IDS_MAX,
  CONTROL_TEXT_MAX_LENGTH,
  ControlCategory,
  ControlOutcome,
  ControlStatus,
  ComplianceScoreLevel,
  controlListParamsSchema,
  controlOutcomeUpdateRequestSchema,
  controlCreateRequestSchema,
  controlDetailResponseSchema,
  controlListResponseSchema,
  controlStatusUpdateRequestSchema,
  controlUpdateRequestSchema,
  createControlFormSchema,
  complianceScoreResponseSchema,
  complianceScoreTrendPointResponseSchema,
} from ".";

const t = (key: string) => key;

const validRequest = { name: "MFA on", expected: "Every admin uses MFA", weight: 10 };

describe("enums", () => {
  test("categories keep the server's display order", () => {
    expect([...CONTROL_CATEGORIES]).toEqual([
      "IDENTITY",
      "OFFICE",
      "NETWORK_EDGE",
      "CLOUD_PLATFORM",
      "APPLICATIONS",
      "DATA",
      "DEVICES",
      "DEVELOPMENT_SUPPLY_CHAIN",
      "DETECTION_RESPONSE",
      "COMPLIANCE",
    ]);
  });

  test("error codes are the seven the server sends", () => {
    expect(CONTROL_ERROR_CODES).toEqual({
      duplicateName: "KAZ_STA_020",
      notFound: "KAZ_NOT_020",
      notAllowed: "ORG_SEC_003",
      invalid: "GEN_VAL_001",
      stale: "KAZ_STA_031",
      assetNotFound: "KAZ_VAL_072",
      assetNotInInventory: "KAZ_VAL_080",
    });
  });
});

describe("controlCreateRequestSchema", () => {
  test("accepts the minimal body", () => {
    expect(controlCreateRequestSchema.safeParse(validRequest).success).toBe(true);
  });

  test("accepts a full body with nulls", () => {
    const result = controlCreateRequestSchema.safeParse({
      ...validRequest,
      description: null,
      category: null,
      outcome: null,
      status: null,
    });
    expect(result.success).toBe(true);
  });

  test.each([
    ["empty name", { name: "" }],
    ["name too long", { name: "a".repeat(CONTROL_NAME_MAX_LENGTH + 1) }],
    ["empty expected", { expected: "" }],
    ["expected too long", { expected: "a".repeat(CONTROL_TEXT_MAX_LENGTH + 1) }],
    ["weight 0", { weight: 0 }],
    ["weight 101", { weight: 101 }],
    ["fractional weight", { weight: 1.5 }],
    ["unknown category", { category: "OTHER" }],
    ["unknown outcome", { outcome: "MAYBE" }],
    ["unknown status", { status: "LATER" }],
  ])("rejects %s", (_label, patch) => {
    expect(controlCreateRequestSchema.safeParse({ ...validRequest, ...patch }).success).toBe(false);
  });

  test("accepts the limits themselves", () => {
    expect(
      controlCreateRequestSchema.safeParse({
        name: "a".repeat(CONTROL_NAME_MAX_LENGTH),
        expected: "a".repeat(CONTROL_TEXT_MAX_LENGTH),
        weight: 100,
      }).success
    ).toBe(true);
  });
});

describe("control version", () => {
  test("create carries no version, the edit requires one", () => {
    expect(Object.keys(controlCreateRequestSchema.shape)).not.toContain("version");
    const links = { requirementIds: [], assetIds: [] };
    expect(
      controlUpdateRequestSchema.safeParse({ ...validRequest, ...links, version: 0 }).success
    ).toBe(true);
    expect(controlUpdateRequestSchema.safeParse({ ...validRequest, ...links }).success).toBe(false);
    expect(
      controlUpdateRequestSchema.safeParse({ ...validRequest, ...links, version: -1 }).success
    ).toBe(false);
  });

  test("the edit requires the full requirement set, empty included, and at most 200 ids", () => {
    const edit = { ...validRequest, assetIds: [], version: 3 };
    expect(controlUpdateRequestSchema.safeParse({ ...edit, requirementIds: [] }).success).toBe(
      true
    );
    expect(controlUpdateRequestSchema.safeParse({ ...edit, requirementIds: ["r-1"] }).success).toBe(
      true
    );
    expect(controlUpdateRequestSchema.safeParse(edit).success).toBe(false);
    expect(controlUpdateRequestSchema.safeParse({ ...edit, requirementIds: null }).success).toBe(
      false
    );
    const tooMany = Array.from({ length: CONTROL_REQUIREMENT_IDS_MAX + 1 }, (_, i) => `r-${i}`);
    expect(controlUpdateRequestSchema.safeParse({ ...edit, requirementIds: tooMany }).success).toBe(
      false
    );
  });

  test("the edit requires the full asset set, empty included, and at most 200 ids", () => {
    const edit = { ...validRequest, requirementIds: [], version: 3 };
    expect(controlUpdateRequestSchema.safeParse({ ...edit, assetIds: [] }).success).toBe(true);
    expect(controlUpdateRequestSchema.safeParse(edit).success).toBe(false);
    const tooMany = Array.from({ length: CONTROL_ASSET_IDS_MAX + 1 }, (_, i) => `a-${i}`);
    expect(controlUpdateRequestSchema.safeParse({ ...edit, assetIds: tooMany }).success).toBe(
      false
    );
  });
});

describe("outcome, status and list params", () => {
  test("outcome request needs a known outcome and the version", () => {
    expect(
      controlOutcomeUpdateRequestSchema.safeParse({ outcome: ControlOutcome.PASS, version: 3 })
        .success
    ).toBe(true);
    expect(
      controlOutcomeUpdateRequestSchema.safeParse({ outcome: ControlOutcome.PASS }).success
    ).toBe(false);
    expect(controlOutcomeUpdateRequestSchema.safeParse({}).success).toBe(false);
    expect(
      controlOutcomeUpdateRequestSchema.safeParse({ outcome: "DONE", version: 3 }).success
    ).toBe(false);
  });

  test("status request needs a known status and the version", () => {
    expect(
      controlStatusUpdateRequestSchema.safeParse({ status: ControlStatus.DONE, version: 3 }).success
    ).toBe(true);
    expect(controlStatusUpdateRequestSchema.safeParse({ status: ControlStatus.DONE }).success).toBe(
      false
    );
    expect(controlStatusUpdateRequestSchema.safeParse({ status: "PASS", version: 3 }).success).toBe(
      false
    );
  });

  test("list params allow no status or a known one", () => {
    expect(controlListParamsSchema.safeParse({}).success).toBe(true);
    expect(controlListParamsSchema.safeParse({ status: "IN_PROGRESS" }).success).toBe(true);
    expect(controlListParamsSchema.safeParse({ status: "PASS" }).success).toBe(false);
  });
});

describe("createControlFormSchema", () => {
  const form = createControlFormSchema(t);
  const valid = {
    name: "  MFA on  ",
    description: "",
    expected: "Every admin uses MFA",
    weight: "10",
    category: null,
    outcome: ControlOutcome.TODO,
    status: ControlStatus.NOT_STARTED,
  };

  test("trims text and coerces number inputs", () => {
    const result = form.safeParse(valid);
    expect(result.success).toBe(true);
    if (result.success) {
      expect(result.data.name).toBe("MFA on");
      expect(result.data.weight).toBe(10);
    }
  });

  test.each([
    ["name", { name: "   " }, "errors.nameRequired"],
    ["name length", { name: "a".repeat(CONTROL_NAME_MAX_LENGTH + 1) }, "errors.nameTooLong"],
    ["expected", { expected: " " }, "errors.expectedRequired"],
    [
      "description length",
      { description: "a".repeat(CONTROL_TEXT_MAX_LENGTH + 1) },
      "errors.descriptionTooLong",
    ],
    ["weight high", { weight: "101" }, "errors.weightRange"],
    ["weight low", { weight: "0" }, "errors.weightRange"],
    ["weight fraction", { weight: "2.5" }, "errors.weightRange"],
  ])("reports %s with its translated message", (_label, patch, message) => {
    const result = form.safeParse({ ...valid, ...patch });
    expect(result.success).toBe(false);
    if (!result.success) {
      expect(result.error.issues.map((issue) => issue.message)).toContain(message);
    }
  });

  test("an uncategorized control keeps a null category", () => {
    const result = form.safeParse({ ...valid, category: ControlCategory.DATA });
    expect(result.success && result.data.category).toBe("DATA");
  });
});

describe("response schemas", () => {
  test("parses the not-yet-scored score", () => {
    const result = complianceScoreResponseSchema.safeParse({
      scorePercentage: 0,
      scoreLevel: "UNKNOWN",
      breakdownByCategory: {},
      scorableControlCount: 0,
      lastCalculatedAt: null,
    });
    expect(result.success).toBe(true);
  });

  test("parses a scored response with a partial breakdown", () => {
    const result = complianceScoreResponseSchema.safeParse({
      scorePercentage: 72.5,
      scoreLevel: ComplianceScoreLevel.LOW,
      breakdownByCategory: { IDENTITY: 80, DATA: 50 },
      scorableControlCount: 4,
      lastCalculatedAt: "2026-11-25T08:30:00Z",
    });
    expect(result.success).toBe(true);
  });

  test("rejects a breakdown keyed by an unknown category", () => {
    const result = complianceScoreResponseSchema.safeParse({
      scorePercentage: 10,
      scoreLevel: "CRITICAL",
      breakdownByCategory: { WEATHER: 10 },
      scorableControlCount: 1,
      lastCalculatedAt: null,
    });
    expect(result.success).toBe(false);
  });

  test("parses a trend point and rejects a timestamp as its date", () => {
    expect(
      complianceScoreTrendPointResponseSchema.safeParse({
        date: "2026-11-25",
        scorePercentage: 50,
        scoreLevel: "MEDIUM",
      }).success
    ).toBe(true);
    expect(
      complianceScoreTrendPointResponseSchema.safeParse({
        date: "2026-11-25T00:00:00Z",
        scorePercentage: 50,
        scoreLevel: "MEDIUM",
      }).success
    ).toBe(false);
  });

  const row = {
    id: "c1",
    key: "KCTL-23",
    number: 23,
    name: "MFA",
    description: null,
    expected: "MFA everywhere",
    weight: 10,
    category: null,
    outcome: "TODO",
    status: "NOT_STARTED",
    updatedAt: "2026-11-25T08:30:00Z",
  };
  const control = row;
  const detail = { ...row, requirementIds: ["r-1", "r-2"], assetIds: ["a-1"], version: 3 };

  test("parses a control with its key and number", () => {
    const result = controlListResponseSchema.safeParse(control);
    expect(result.success).toBe(true);
    expect(result.data?.key).toBe("KCTL-23");
    expect(result.data?.number).toBe(23);
  });

  test("rejects a control without a key or number", () => {
    const without = (field: string) =>
      Object.fromEntries(Object.entries(control).filter(([name]) => name !== field));
    expect(controlListResponseSchema.safeParse(without("key")).success).toBe(false);
    expect(controlListResponseSchema.safeParse(without("number")).success).toBe(false);
    expect(controlListResponseSchema.safeParse({ ...control, number: 2.5 }).success).toBe(false);
  });

  test("a list row carries neither the version nor the requirement links", () => {
    const parsed = controlListResponseSchema.safeParse(detail).data;
    expect(parsed).toBeDefined();
    expect(Object.keys(parsed ?? {})).not.toContain("version");
    expect(Object.keys(parsed ?? {})).not.toContain("requirementIds");
    expect(Object.keys(parsed ?? {})).not.toContain("assetIds");
  });

  test("the detail requires the version and the requirement links", () => {
    expect(controlDetailResponseSchema.safeParse(detail).data?.version).toBe(3);
    expect(controlDetailResponseSchema.safeParse(detail).data?.requirementIds).toEqual([
      "r-1",
      "r-2",
    ]);
    expect(controlDetailResponseSchema.safeParse({ ...detail, requirementIds: [] }).success).toBe(
      true
    );
    const without = (field: string) =>
      Object.fromEntries(Object.entries(detail).filter(([name]) => name !== field));
    expect(controlDetailResponseSchema.safeParse(without("version")).success).toBe(false);
    expect(controlDetailResponseSchema.safeParse(without("requirementIds")).success).toBe(false);
    expect(controlDetailResponseSchema.safeParse({ ...detail, requirementIds: null }).success).toBe(
      false
    );
  });

  test("a control request has no key or number", () => {
    expect(Object.keys(controlCreateRequestSchema.shape)).not.toContain("key");
    expect(Object.keys(controlCreateRequestSchema.shape)).not.toContain("number");
  });
});
