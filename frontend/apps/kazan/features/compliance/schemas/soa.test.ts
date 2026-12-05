import { describe, expect, test } from "bun:test";
import {
  COMPLIANCE_REQUIREMENT_STATUSES,
  JUSTIFICATION_MAX_LENGTH,
  complianceFrameworkSchema,
  complianceRequirementSchema,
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

  test("a justification over the limit is refused", () => {
    const long = "x".repeat(JUSTIFICATION_MAX_LENGTH + 1);
    expect(schema.safeParse({ applicable: "no", justification: long }).success).toBe(false);
  });
});

describe("Statement of Applicability responses", () => {
  test("a requirement row and a framework parse as the server sends them", () => {
    expect(
      complianceRequirementSchema.safeParse({
        id: "r-1",
        key: "ISO27001:2022/A.8.13",
        frameworkKey: "ISO27001:2022",
        code: "A.8.13",
        title: "Information backup",
        theme: "TECHNOLOGICAL",
        sortOrder: 80,
        applicable: true,
        justification: null,
        applicabilityUpdatedAt: null,
        status: "MET",
        controls: [{ id: "c-1", key: "KCTL-51", name: "Backups", outcome: "PASS" }],
      }).success
    ).toBe(true);
    expect(
      complianceFrameworkSchema.safeParse({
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
          metCount: 40,
          partialCount: 10,
          notMetCount: 5,
          unknownCount: 5,
          gapCount: 30,
          readinessPercentage: 50,
        },
      }).success
    ).toBe(true);
  });

  test("statuses list every derived status", () => {
    expect([...COMPLIANCE_REQUIREMENT_STATUSES].sort()).toEqual([
      "GAP",
      "MET",
      "NOT_APPLICABLE",
      "NOT_MET",
      "PARTIAL",
      "UNKNOWN",
    ]);
  });
});
