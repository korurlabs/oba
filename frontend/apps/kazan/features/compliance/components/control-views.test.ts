import { describe, expect, test } from "bun:test";
import type { ControlListResponse } from "../schemas";
import { resolveDropStatus } from "./control-kanban";
import { toControlTableRows } from "./control-table";

function makeControl(
  id: string,
  status: ControlListResponse["status"],
  category: ControlListResponse["category"]
): ControlListResponse {
  const number = Number(id.slice(1));
  return {
    id,
    key: `KCTL-${String(number).padStart(2, "0")}`,
    number,
    name: id,
    description: null,
    expected: "holds",
    weight: 5,
    category,
    outcome: "TODO",
    status,
    updatedAt: new Date("2026-11-25T08:30:00Z"),
  } as unknown as ControlListResponse;
}

describe("resolveDropStatus", () => {
  const controls = [makeControl("c1", "IN_PROGRESS", "DATA"), makeControl("c2", "DONE", "DATA")];

  test("a drop on a column takes that column's status", () => {
    expect(resolveDropStatus("NOT_APPLICABLE", undefined, controls)).toBe("NOT_APPLICABLE");
  });

  test("a drop on a card takes its sortable container, then the card's status", () => {
    expect(resolveDropStatus("c2", "NOT_STARTED", controls)).toBe("NOT_STARTED");
    expect(resolveDropStatus("c2", undefined, controls)).toBe("DONE");
  });

  test("a drop on anything else moves nothing", () => {
    expect(resolveDropStatus("elsewhere", "not-a-status", controls)).toBeNull();
  });
});

describe("toControlTableRows", () => {
  test("makes one heading row per group that holds the group's controls", () => {
    const identity = [makeControl("c1", "DONE", "IDENTITY"), makeControl("c2", "DONE", "IDENTITY")];
    const none = [makeControl("c3", "DONE", null)];
    const rows = toControlTableRows([
      { category: "IDENTITY", controls: identity },
      { category: null, controls: none },
      { category: "DATA", controls: [] },
    ]);

    expect(rows.map((row) => row.id)).toEqual(["category:IDENTITY", "category:NONE"]);
    expect(rows[0]?.groupControls).toEqual(identity);
    expect(rows[1]?.groupControls).toEqual(none);
    expect(rows[0]?.name).toBe("c1");
  });
});
