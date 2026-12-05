import { describe, expect, test } from "bun:test";
import { ApiError } from "@oba/shared/api/axios";
import type { ComplianceReadiness, ComplianceRequirement } from "../schemas";
import {
  NO_READINESS,
  applicabilityErrorKey,
  applicabilityFormDefaults,
  applicabilityFormToRequest,
  formatReadiness,
} from "./readiness";

function readiness(overrides: Partial<ComplianceReadiness>): ComplianceReadiness {
  return {
    requirementCount: 10,
    applicableCount: 9,
    notApplicableCount: 1,
    metCount: 4,
    partialCount: 2,
    notMetCount: 1,
    unknownCount: 0,
    gapCount: 2,
    readinessPercentage: 56,
    ...overrides,
  };
}

describe("formatReadiness", () => {
  test("prints the server's percentage", () => {
    expect(formatReadiness(readiness({}))).toBe("56%");
    expect(formatReadiness(readiness({ readinessPercentage: 0 }))).toBe("0%");
    expect(formatReadiness(readiness({ readinessPercentage: 100 }))).toBe("100%");
  });

  test("prints a dash, not 0 %, when nothing is applicable", () => {
    expect(
      formatReadiness(
        readiness({ applicableCount: 0, notApplicableCount: 10, readinessPercentage: 0 })
      )
    ).toBe(NO_READINESS);
  });

  test("keeps an out-of-range value within 0 to 100", () => {
    expect(formatReadiness(readiness({ readinessPercentage: 140 }))).toBe("100%");
    expect(formatReadiness(readiness({ readinessPercentage: -3 }))).toBe("0%");
  });
});

describe("applicability form", () => {
  test("a requirement without a decision starts as applicable with no justification", () => {
    expect(applicabilityFormDefaults(undefined)).toEqual({ applicable: "yes", justification: "" });
    expect(
      applicabilityFormDefaults({
        applicable: false,
        justification: "No offices",
      } as ComplianceRequirement)
    ).toEqual({ applicable: "no", justification: "No offices" });
  });

  test("sends a blank justification as null and trims the rest", () => {
    expect(applicabilityFormToRequest({ applicable: "yes", justification: "  " })).toEqual({
      applicable: true,
      justification: null,
    });
    expect(applicabilityFormToRequest({ applicable: "no", justification: " No offices " })).toEqual(
      {
        applicable: false,
        justification: "No offices",
      }
    );
  });
});

describe("applicabilityErrorKey", () => {
  test.each([
    ["KAZ_NOT_024", "notFound"],
    ["KAZ_VAL_067", "justificationRequired"],
    ["ORG_SEC_003", "notAllowed"],
    ["GEN_VAL_001", "invalid"],
  ])("%s maps to %s", (code, key) => {
    expect(applicabilityErrorKey(new ApiError("refused", { code }))).toBe(key as "notFound");
  });

  test("an unknown code and a plain error give null", () => {
    expect(applicabilityErrorKey(new ApiError("refused", { code: "OTHER_001" }))).toBeNull();
    expect(applicabilityErrorKey(new Error("boom"))).toBeNull();
  });
});
