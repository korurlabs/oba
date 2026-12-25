import { describe, expect, test } from "bun:test";
import { documentPeriod } from "./document-periods";

// Friday 18 December 2026; its week began on Monday the 14th.
const TODAY = "2026-12-18";

describe("documentPeriod", () => {
  test.each([
    ["2026-12-14", TODAY, "thisWeek"],
    ["2026-12-13", TODAY, "thisMonth"],
    ["2026-11-30", TODAY, "thisYear"],
    ["2025-12-18", TODAY, "earlier"],
    // A Sunday still belongs to the week it ends.
    ["2026-12-14", "2026-12-20", "thisWeek"],
    // Friday 1 January 2027: its week began in December of the year before.
    ["2026-12-28", "2027-01-01", "thisWeek"],
    ["2026-12-27", "2027-01-01", "earlier"],
  ] as const)("%s, seen on %s, is %s", (day, today, period) => {
    expect(documentPeriod(day, today)).toBe(period);
  });
});
