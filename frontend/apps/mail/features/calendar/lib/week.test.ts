import { describe, expect, test } from "bun:test";
import { daysOfWeek, hoursOf, mondayOf, weekNumberOf } from "./week";

describe("the calendar's week", () => {
  test("starts on Monday, also for a Sunday and across the year", () => {
    expect(mondayOf("2026-12-21")).toBe("2026-12-21");
    expect(mondayOf("2026-12-27")).toBe("2026-12-21");
    expect(mondayOf("2027-01-01")).toBe("2026-12-28");
  });

  test("has the ISO number, which can belong to the other year", () => {
    expect(weekNumberOf("2026-12-21")).toBe(52);
    expect(weekNumberOf("2026-12-28")).toBe(53);
    expect(weekNumberOf("2027-01-04")).toBe(1);
    expect(weekNumberOf("2024-12-30")).toBe(1);
  });

  test("shows the weekend only when something is planned in it", () => {
    expect(daysOfWeek("2026-12-21", ["2026-12-22"])).toHaveLength(5);
    expect(daysOfWeek("2026-12-21", ["2026-12-26"])).toHaveLength(6);
    expect(daysOfWeek("2026-12-21", ["2026-12-27"])).toHaveLength(7);
  });

  test("reads a time of day as hours", () => {
    expect(hoursOf("15:30")).toBe(15.5);
  });
});
