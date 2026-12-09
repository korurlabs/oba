import { describe, expect, test } from "bun:test";
import type { EvidenceControl } from "../schemas";
import { drillTicketControl, withDrillControl } from "./register-forms";

const restoreControl: EvidenceControl = {
  id: "c-7",
  key: "KCTL-07",
  name: "Backups are restored and tested",
  outcome: "PASS",
};

describe("drillTicketControl", () => {
  test("reads the control of the picked drill ticket", () => {
    const tickets = [
      { id: "t-1", control: null },
      { id: "t-2", control: restoreControl },
    ];
    expect(drillTicketControl("t-2", tickets)).toEqual(restoreControl);
  });

  test("is null for a ticket without a control, one not listed and no pick", () => {
    const tickets = [
      { id: "t-1", control: null },
      { id: "t-3" },
      { id: "t-2", control: restoreControl },
    ];
    expect(drillTicketControl("t-1", tickets)).toBeNull();
    expect(drillTicketControl("t-3", tickets)).toBeNull();
    expect(drillTicketControl("t-9", tickets)).toBeNull();
    expect(drillTicketControl("", tickets)).toBeNull();
  });
});

describe("withDrillControl", () => {
  test("adds the drill's control after the controls already chosen", () => {
    expect(withDrillControl(["c-1"], "c-7")).toEqual(["c-1", "c-7"]);
    expect(withDrillControl([], "c-7")).toEqual(["c-7"]);
  });

  test("keeps the same set when it already holds the drill's control", () => {
    const controlIds = ["c-7", "c-1"];
    expect(withDrillControl(controlIds, "c-7")).toBe(controlIds);
  });
});
