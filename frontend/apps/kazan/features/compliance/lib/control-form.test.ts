import { describe, expect, test } from "bun:test";
import {
  ControlOutcome,
  ControlStatus,
  type Control,
  type ControlFormValues,
  CONTROL_OUTCOMES,
} from "../schemas";
import {
  CONTROL_DEFAULT_WEIGHT,
  controlFormDefaults,
  controlFormToRequest,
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
    const control: Control = {
      id: "c1",
      key: "KCTL-01",
      number: 1,
      name: "MFA",
      description: null,
      expected: "MFA everywhere",
      weight: 30,
      sortOrder: 4,
      category: "IDENTITY",
      outcome: "FAIL",
      status: "IN_PROGRESS",
      updatedAt: new Date("2026-11-25T08:30:00Z"),
    } as unknown as Control;
    const defaults = controlFormDefaults(control);
    expect(defaults).toEqual({
      name: "MFA",
      description: "",
      expected: "MFA everywhere",
      weight: 30,
      sortOrder: 4,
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
    sortOrder: 0,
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
});
