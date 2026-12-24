import { describe, expect, test } from "bun:test";
import { daysOfWeek } from "./week";

describe("the calendar's week", () => {
  test("shows the weekend only when something is planned in it", () => {
    expect(daysOfWeek("2026-12-21", ["2026-12-22"])).toHaveLength(5);
    expect(daysOfWeek("2026-12-21", ["2026-12-26"])).toHaveLength(6);
    expect(daysOfWeek("2026-12-21", ["2026-12-27"])).toHaveLength(7);
  });
});
