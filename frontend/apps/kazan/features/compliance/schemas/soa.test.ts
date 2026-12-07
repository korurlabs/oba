import { describe, expect, test } from "bun:test";
import {
  ComplianceRequirementStatusSchema,
  JUSTIFICATION_MAX_LENGTH,
  frameworkListResponseSchema,
  requirementListResponseSchema,
  createApplicabilityFormSchema,
} from ".";

const t = (key: string) => key;

describe("applicability form schema", () => {
  const schema = createApplicabilityFormSchema(t);

  test("excluding a requirement refuses a blank justification", () => {
    const blank = schema.safeParse({ applicable: "no", justification: "   " });
    expect(blank.success).toBe(false);
    expect(blank.error?.issues[0]?.path).toEqual(["justification"]);
    expect(blank.error?.issues[0]?.message).toBe("soa.errors.justificationRequired");
    expect(schema.safeParse({ applicable: "no", justification: "No offices" }).success).toBe(true);
  });

  test("including a requirement needs no justification", () => {
    expect(schema.safeParse({ applicable: "yes", justification: "" }).success).toBe(true);
  });

  test("including a requirement accepts a reason for inclusion", () => {
    const parsed = schema.safeParse({ applicable: "yes", justification: "  Contract  " });
    expect(parsed.success).toBe(true);
    expect(parsed.data?.justification).toBe("Contract");
  });

  test("a justification over the limit is refused", () => {
    const long = "x".repeat(JUSTIFICATION_MAX_LENGTH + 1);
    expect(schema.safeParse({ applicable: "no", justification: long }).success).toBe(false);
  });
});

describe("Statement of Applicability responses", () => {
  // A row as the API answers it.
  const apiRow = {
    id: "2b3c4d5e-6f7a-4b8c-9d0e-1f2a3b4c5d6e",
    key: "ISO27001:2022/A.8.13",
    frameworkKey: "ISO27001:2022",
    code: "A.8.13",
    title: "Information backup",
    description: "Keep copies of data and systems you can restore.",
    guidance: "Daily immutable backups with a tested restore.",
    theme: "TECHNOLOGICAL",
    applicable: true,
    justification: null,
    applicabilityUpdatedAt: null,
    applicabilityUpdatedById: null,
    applicabilityUpdatedByFirstName: null,
    applicabilityUpdatedByLastName: null,
    status: "PARTIALLY_IMPLEMENTED",
    controls: [
      { id: "6f7a", key: "KCTL-51", name: "Immutable database backups", outcome: "PASS" },
      { id: "7a8b", key: "KCTL-52", name: "Restore drill", outcome: "TODO" },
    ],
  };

  test("a requirement row parses as the contract shows it, also with a decision and no theme", () => {
    expect(requirementListResponseSchema.safeParse(apiRow).success).toBe(true);
    expect(
      requirementListResponseSchema.safeParse({
        ...apiRow,
        theme: null,
        applicable: false,
        justification: "No physical premises",
        applicabilityUpdatedAt: "2026-12-06T09:00:00Z",
        applicabilityUpdatedById: "u-1",
        applicabilityUpdatedByFirstName: "Ayla",
        applicabilityUpdatedByLastName: "Demir",
        status: "NOT_APPLICABLE",
      }).success
    ).toBe(true);
    expect(requirementListResponseSchema.safeParse({ ...apiRow, theme: "OTHER" }).success).toBe(
      false
    );
  });

  test("a framework parses as the server sends it", () => {
    expect(
      frameworkListResponseSchema.safeParse({
        id: "f-1",
        key: "ISO27001:2022",
        name: "ISO/IEC 27001",
        version: "2022",
        publisher: "ISO/IEC",
        description: null,
        readiness: {
          requirementCount: 93,
          applicableCount: 90,
          notApplicableCount: 3,
          implementedCount: 40,
          partiallyImplementedCount: 10,
          notImplementedCount: 40,
          readinessPercentage: 50,
        },
      }).success
    ).toBe(true);
  });

  test("statuses are the four ISO SoA values", () => {
    expect([...ComplianceRequirementStatusSchema.options]).toEqual([
      "IMPLEMENTED",
      "PARTIALLY_IMPLEMENTED",
      "NOT_IMPLEMENTED",
      "NOT_APPLICABLE",
    ]);
    expect(requirementListResponseSchema.safeParse({ ...apiRow, status: "GAP" }).success).toBe(
      false
    );
  });

  test("readiness has one count per status", () => {
    expect(
      frameworkListResponseSchema.safeParse({
        id: "f-1",
        key: "ISO27001:2022",
        name: "ISO/IEC 27001",
        version: "2022",
        publisher: "ISO/IEC",
        description: null,
        readiness: {
          requirementCount: 93,
          applicableCount: 93,
          notApplicableCount: 0,
          metCount: 1,
          partialCount: 0,
          notMetCount: 0,
          unknownCount: 0,
          gapCount: 92,
          readinessPercentage: 1,
        },
      }).success
    ).toBe(false);
  });
});
