import { describe, expect, test } from "bun:test";
import { documentPeriod, groupByPeriod } from "./document-periods";

// Friday 18 December 2026; its week began on Monday the 14th.
const TODAY = "2026-12-18";

describe("documentPeriod", () => {
  test("the week starts on Monday, whatever month that falls in", () => {
    expect(documentPeriod("2026-12-14", TODAY)).toEqual({ kind: "thisWeek" });
    expect(documentPeriod("2026-12-13", TODAY)).toEqual({ kind: "thisMonth", month: "2026-12" });
    // Friday 1 January 2027: its week began in December.
    expect(documentPeriod("2026-12-28", "2027-01-01")).toEqual({ kind: "thisWeek" });
    expect(documentPeriod("2026-12-27", "2027-01-01")).toEqual({ kind: "month", month: "2026-12" });
  });

  test("a Sunday still belongs to the week before it ends", () => {
    expect(documentPeriod("2026-12-14", "2026-12-20")).toEqual({ kind: "thisWeek" });
  });

  test("the same month of another year is a month of its own", () => {
    expect(documentPeriod("2025-12-18", TODAY)).toEqual({ kind: "month", month: "2025-12" });
  });
});

describe("groupByPeriod", () => {
  test("keeps the order and starts a group where the period changes", () => {
    const days = ["2026-12-18", "2026-12-15", "2026-12-04", "2026-11-28", "2026-11-02"];
    const groups = groupByPeriod(days, (day) => day, TODAY);
    expect(groups.map((group) => [group.period.kind, group.items])).toEqual([
      ["thisWeek", ["2026-12-18", "2026-12-15"]],
      ["thisMonth", ["2026-12-04"]],
      ["month", ["2026-11-28", "2026-11-02"]],
    ]);
  });
});
