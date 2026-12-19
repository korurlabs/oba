import { describe, expect, test } from "bun:test";
import { filterByDrillType } from "./drill-type-filter";

const drills = [
  { key: "OPS-1", drillType: "PROCEDURE_TEST" as const },
  { key: "OPS-2", drillType: "RESPONSE_EXERCISE" as const },
  { key: "OPS-3", drillType: "CHAOS_EXPERIMENT" as const },
  { key: "OPS-4", drillType: null },
];

const keysOf = (list: { key: string }[]) => list.map((drill) => drill.key);

describe("filterByDrillType", () => {
  test("keeps every drill when no type is chosen", () => {
    expect(keysOf(filterByDrillType(drills, null))).toEqual(["OPS-1", "OPS-2", "OPS-3", "OPS-4"]);
    expect(keysOf(filterByDrillType(drills, []))).toEqual(["OPS-1", "OPS-2", "OPS-3", "OPS-4"]);
  });

  test("keeps only the drills of the one chosen type", () => {
    expect(keysOf(filterByDrillType(drills, ["RESPONSE_EXERCISE"]))).toEqual(["OPS-2"]);
  });

  test("keeps the drills of every chosen type", () => {
    expect(keysOf(filterByDrillType(drills, ["PROCEDURE_TEST", "CHAOS_EXPERIMENT"]))).toEqual([
      "OPS-1",
      "OPS-3",
    ]);
  });
});
