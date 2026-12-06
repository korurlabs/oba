import { describe, expect, test } from "bun:test";
import type { ComplianceReadiness, ComplianceRequirement } from "../schemas";
import { NO_VALUE } from "./display";
import { applicabilityFormDefaults, applicabilityFormToRequest } from "./applicability-form";
import { formatReadiness, readinessWidth } from "./readiness";

function readiness(overrides: Partial<ComplianceReadiness>): ComplianceReadiness {
  return {
    requirementCount: 10,
    applicableCount: 9,
    notApplicableCount: 1,
    implementedCount: 4,
    partiallyImplementedCount: 2,
    notImplementedCount: 3,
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
    ).toBe(NO_VALUE);
  });

  test("keeps an out-of-range value within 0 to 100", () => {
    expect(formatReadiness(readiness({ readinessPercentage: 140 }))).toBe("100%");
    expect(formatReadiness(readiness({ readinessPercentage: -3 }))).toBe("0%");
  });
});

describe("readinessWidth", () => {
  test("is the clamped percentage, and 0 when nothing is applicable", () => {
    expect(readinessWidth(readiness({}))).toBe(56);
    expect(readinessWidth(readiness({ readinessPercentage: 140 }))).toBe(100);
    expect(readinessWidth(readiness({ applicableCount: 0, readinessPercentage: 40 }))).toBe(0);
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
