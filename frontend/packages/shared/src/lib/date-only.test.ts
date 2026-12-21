import { afterEach, describe, expect, test } from "bun:test";
import { addMonthsToDateOnly, endOfLocalDayIso, toDateOnly } from "./date-only";

/**
 * The time zone of this process, which Bun applies to every later Date. The
 * tests set it to view a picked day from both sides of UTC.
 */
const env = process.env as Record<string, string | undefined>;
const ZONE_VARIABLE = "TZ";
const originalTimeZone = env[ZONE_VARIABLE];

function setTimeZone(zone: string | undefined): void {
  if (zone === undefined) {
    delete env[ZONE_VARIABLE];
  } else {
    env[ZONE_VARIABLE] = zone;
  }
}

afterEach(() => {
  setTimeZone(originalTimeZone);
});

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
  test("is the end of the day in a zone west of UTC, as a UTC instant", () => {
    setTimeZone("America/Los_Angeles");
    expect(endOfLocalDayIso("2027-03-15")).toBe("2027-03-16T06:59:59.999Z");
  });

  test("is the end of the day in a zone east of UTC, as a UTC instant", () => {
    setTimeZone("Asia/Tokyo");
    expect(endOfLocalDayIso("2027-03-15")).toBe("2027-03-15T14:59:59.999Z");
  });

  test("keeps the local end of the day on a daylight saving change", () => {
    setTimeZone("Europe/Amsterdam");
    expect(endOfLocalDayIso("2027-03-28")).toBe("2027-03-28T21:59:59.999Z");
    expect(endOfLocalDayIso("2027-10-31")).toBe("2027-10-31T22:59:59.999Z");
  });

  test("reads back as the same day for the viewer", () => {
    for (const zone of ["America/Los_Angeles", "Asia/Tokyo", "UTC"]) {
      setTimeZone(zone);
      expect(toDateOnly(new Date(endOfLocalDayIso("2027-03-15")))).toBe("2027-03-15");
    }
  });

  test("a value that is not a day gives an empty string", () => {
    expect(endOfLocalDayIso("")).toBe("");
    expect(endOfLocalDayIso("2027-02-30")).toBe("");
  });
});
