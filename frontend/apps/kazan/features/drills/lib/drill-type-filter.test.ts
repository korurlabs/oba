import { describe, expect, test } from "bun:test";
import { drillTypeParser, filterByDrillType } from "./drill-type-filter";

const drills = [
  { key: "OPS-1", drillType: "PROCEDURE_TEST" as const },
  { key: "OPS-2", drillType: "RESPONSE_EXERCISE" as const },
  { key: "OPS-3", drillType: "CHAOS_EXPERIMENT" as const },
  { key: "OPS-4", drillType: null },
];

describe("filterByDrillType", () => {
  test("keeps every drill without a type to filter by", () => {
    expect(filterByDrillType(drills, null).map((drill) => drill.key)).toEqual([
      "OPS-1",
      "OPS-2",
      "OPS-3",
      "OPS-4",
    ]);
  });

  test("keeps only the drills of the chosen type", () => {
    expect(filterByDrillType(drills, "RESPONSE_EXERCISE").map((drill) => drill.key)).toEqual([
      "OPS-2",
    ]);
    expect(filterByDrillType(drills, "CHAOS_EXPERIMENT").map((drill) => drill.key)).toEqual([
      "OPS-3",
    ]);
  });
});

describe("drillTypeParser", () => {
  test("reads each drill type and ignores an unknown value", () => {
    expect(drillTypeParser.parse("PROCEDURE_TEST")).toBe("PROCEDURE_TEST");
    expect(drillTypeParser.parse("RESPONSE_EXERCISE")).toBe("RESPONSE_EXERCISE");
    expect(drillTypeParser.parse("DISASTER")).toBeNull();
  });
});
