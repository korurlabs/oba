import { describe, expect, test } from "bun:test";
import type { RequirementListResponse } from "../schemas";
import { applicabilityFormDefaults, applicabilityFormToRequest } from "./applicability-form";

function makeRequirement(
  overrides: Partial<RequirementListResponse> = {}
): RequirementListResponse {
  return {
    id: "r-1",
    key: "ISO27001:2022/A.8.13",
    frameworkKey: "ISO27001:2022",
    code: "A.8.13",
    title: "Information backup",
    description: "Keep copies you can restore.",
    guidance: "Daily immutable backups.",
    theme: "TECHNOLOGICAL",
    applicable: true,
    justification: null,
    applicabilityUpdatedAt: null,
    applicabilityUpdatedById: null,
    applicabilityUpdatedByFirstName: null,
    applicabilityUpdatedByLastName: null,
    status: "IMPLEMENTED",
    controls: [],
    ...overrides,
  };
}

describe("applicabilityFormToRequest", () => {
  test("an applicable requirement saves with a reason for inclusion", () => {
    expect(applicabilityFormToRequest({ applicable: "yes", justification: " Contract " })).toEqual({
      applicable: true,
      justification: "Contract",
    });
  });

  test("an applicable requirement saves without a reason, sent as null", () => {
    expect(applicabilityFormToRequest({ applicable: "yes", justification: "   " })).toEqual({
      applicable: true,
      justification: null,
    });
  });

  test("a not applicable requirement sends its justification", () => {
    expect(applicabilityFormToRequest({ applicable: "no", justification: "No offices" })).toEqual({
      applicable: false,
      justification: "No offices",
    });
  });
});

describe("applicabilityFormDefaults", () => {
  test("an applicable requirement starts with its reason for inclusion", () => {
    expect(applicabilityFormDefaults(makeRequirement({ justification: "Contract" }))).toEqual({
      applicable: "yes",
      justification: "Contract",
    });
  });

  test("a not applicable requirement starts with its justification", () => {
    expect(
      applicabilityFormDefaults(makeRequirement({ applicable: false, justification: "No offices" }))
    ).toEqual({ applicable: "no", justification: "No offices" });
  });

  test("without a requirement the form starts applicable and empty", () => {
    expect(applicabilityFormDefaults(undefined)).toEqual({ applicable: "yes", justification: "" });
  });
});
