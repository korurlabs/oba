import { describe, expect, test } from "bun:test";
import {
  ControlOutcome,
  ControlStatus,
  type ControlListResponse,
  type ControlFormValues,
  CONTROL_OUTCOMES,
} from "../schemas";
import {
  CONTROL_DEFAULT_WEIGHT,
  controlFormDefaults,
  controlFormToRequest,
  controlFormToUpdateRequest,
  deriveControlStatus,
} from "./control-form";

describe("deriveControlStatus", () => {
  test.each([
    ["TODO", "NOT_STARTED"],
    ["NOT_APPLICABLE", "NOT_APPLICABLE"],
    ["PASS", "DONE"],
    ["PARTIAL", "DONE"],
    ["FAIL", "DONE"],
    ["NO_LICENSE", "DONE"],
  ])("%s gives %s", (outcome, status) => {
    expect(deriveControlStatus(outcome as ControlOutcome)).toBe(status as ControlStatus);
  });

  test("covers every outcome", () => {
    for (const outcome of CONTROL_OUTCOMES) {
      expect(deriveControlStatus(outcome)).toBeDefined();
    }
  });
});

describe("controlFormDefaults", () => {
  test("a new control starts as TODO and not started", () => {
    const defaults = controlFormDefaults();
    expect(defaults.weight).toBe(CONTROL_DEFAULT_WEIGHT);
    expect(defaults.outcome).toBe(ControlOutcome.TODO);
    expect(defaults.status).toBe(ControlStatus.NOT_STARTED);
    expect(defaults.category).toBeNull();
    expect(defaults.name).toBe("");
  });

  test("an edit prefills from the control and turns a null description into empty", () => {
    const control: ControlListResponse = {
      id: "c1",
      key: "KCTL-01",
      number: 1,
      name: "MFA",
      description: null,
      expected: "MFA everywhere",
      weight: 30,
      category: "IDENTITY",
      outcome: "FAIL",
      status: "IN_PROGRESS",
      updatedAt: new Date("2026-11-25T08:30:00Z"),
    } as unknown as ControlListResponse;
    const defaults = controlFormDefaults(control);
    expect(defaults).toEqual({
      name: "MFA",
      description: "",
      expected: "MFA everywhere",
      weight: 30,
      category: "IDENTITY",
      outcome: "FAIL",
      status: "IN_PROGRESS",
    });
  });
});

describe("controlFormToRequest", () => {
  const values: ControlFormValues = {
    name: "MFA",
    description: "",
    expected: "MFA everywhere",
    weight: 10,
    category: null,
    outcome: "PASS",
    status: "DONE",
  };

  test("sends an empty description as null and always sends outcome and status", () => {
    const request = controlFormToRequest(values);
    expect(request.description).toBeNull();
    expect(request.outcome).toBe("PASS");
    expect(request.status).toBe("DONE");
  });

  test("keeps a filled description", () => {
    expect(controlFormToRequest({ ...values, description: "why" }).description).toBe("why");
  });

  test("a create request carries no version", () => {
    expect(controlFormToRequest(values)).not.toHaveProperty("version");
  });
});

describe("controlFormToUpdateRequest", () => {
  const edited: ControlFormValues = {
    name: "MFA",
    description: "",
    expected: "MFA everywhere",
    weight: 10,
    category: null,
    outcome: "PASS",
    status: "DONE",
  };

  test("sends the detail's version and requirement links unchanged with the edited fields", () => {
    const request = controlFormToUpdateRequest(edited, {
      version: 7,
      requirementIds: ["r-1", "r-2"],
      assetIds: ["a-1"],
    });
    expect(request).toEqual({
      name: "MFA",
      description: null,
      expected: "MFA everywhere",
      weight: 10,
      category: null,
      outcome: "PASS",
      status: "DONE",
      requirementIds: ["r-1", "r-2"],
      assetIds: ["a-1"],
      version: 7,
    });
  });

  test("sends an empty set when the control serves no requirement", () => {
    const request = controlFormToUpdateRequest(edited, {
      version: 0,
      requirementIds: [],
      assetIds: [],
    });
    expect(request.requirementIds).toEqual([]);
    expect(request.assetIds).toEqual([]);
    expect(request.version).toBe(0);
  });
});
