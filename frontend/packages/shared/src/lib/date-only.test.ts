import { describe, expect, test } from "bun:test";
import { addMonthsToDateOnly, endOfLocalDayIso, toDateOnly } from "./date-only";

/**
 * The expected end of a `YYYY-MM-DD` day, built from local-time fields, so the
 * expectation holds in whatever zone the runner uses.
 */
function localEndOfDay(day: string): string {
  const [year, month, date]: number[] = day.split("-").map(Number);
  return new Date(year, month - 1, date, 23, 59, 59, 999).toISOString();
}

describe("addMonthsToDateOnly", () => {
  test("moves the day by whole months, across a year end", () => {
    expect(addMonthsToDateOnly("2026-12-09", 6)).toBe("2027-06-09");
    expect(addMonthsToDateOnly("2026-12-09", 24)).toBe("2028-12-09");
    expect(addMonthsToDateOnly("2027-01-15", -2)).toBe("2026-11-15");
  });

  test("a day the target month lacks becomes its last day", () => {
    expect(addMonthsToDateOnly("2026-08-31", 6)).toBe("2027-02-28");
    expect(addMonthsToDateOnly("2027-08-31", 6)).toBe("2028-02-29");
    expect(addMonthsToDateOnly("2026-03-31", 1)).toBe("2026-04-30");
  });

  test("a value that is not a day gives an empty string", () => {
    expect(addMonthsToDateOnly("", 6)).toBe("");
    expect(addMonthsToDateOnly("2026-02-30", 6)).toBe("");
  });
});

describe("endOfLocalDayIso", () => {
  test("is the local end of the day, as a UTC instant", () => {
    expect(endOfLocalDayIso("2027-03-15")).toBe(localEndOfDay("2027-03-15"));
  });

  test("is not the UTC end of the day when the runner zone is not UTC", () => {
    const utcEnd: string = "2027-03-15T23:59:59.999Z";
    const offset: number = new Date(2027, 2, 15, 12).getTimezoneOffset();
    if (offset === 0) {
      expect(endOfLocalDayIso("2027-03-15")).toBe(utcEnd);
    } else {
      expect(endOfLocalDayIso("2027-03-15")).not.toBe(utcEnd);
    }
  });

  test("keeps the local end of the day on a daylight saving change", () => {
    const changeDays: string[] = ["2027-03-14", "2027-03-28", "2027-10-31", "2027-11-07"];
    for (const day of changeDays) {
      expect(endOfLocalDayIso(day)).toBe(localEndOfDay(day));
    }
  });

  test("reads back as the same day for the viewer", () => {
    const days: string[] = ["2027-03-15", "2027-03-28", "2027-10-31"];
    for (const day of days) {
      expect(toDateOnly(new Date(endOfLocalDayIso(day)))).toBe(day);
    }
  });

  test("a value that is not a day gives an empty string", () => {
    expect(endOfLocalDayIso("")).toBe("");
    expect(endOfLocalDayIso("2027-02-30")).toBe("");
  });
});
