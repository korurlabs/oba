import { describe, expect, spyOn, test } from "bun:test";
import {
  addMonthsToDateOnly,
  endOfLocalDayIso,
  formatDateOnlyLong,
  formatDateOnlyRange,
  formatDateOnlyWeekday,
  isoWeekOfDateOnly,
  localDayRange,
  mondayOfDateOnly,
  toDateOnly,
} from "./date-only";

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

describe("localDayRange", () => {
  test("runs from the start of the first day to the start of the day after the last", () => {
    expect(localDayRange("2026-12-21", "2026-12-27", "Europe/Istanbul")).toEqual({
      from: "2026-12-20T21:00:00.000Z",
      to: "2026-12-27T21:00:00.000Z",
    });
  });

  test("a week with a change to summer time is an hour shorter", () => {
    expect(localDayRange("2027-03-22", "2027-03-28", "Europe/Amsterdam")).toEqual({
      from: "2027-03-21T23:00:00.000Z",
      to: "2027-03-28T22:00:00.000Z",
    });
  });

  test("a week with the change back to winter time is an hour longer", () => {
    expect(localDayRange("2026-10-19", "2026-10-25", "Europe/Amsterdam")).toEqual({
      from: "2026-10-18T22:00:00.000Z",
      to: "2026-10-25T23:00:00.000Z",
    });
  });

  test("a zone west of UTC and one with half hours", () => {
    expect(localDayRange("2026-12-24", "2026-12-24", "America/New_York")).toEqual({
      from: "2026-12-24T05:00:00.000Z",
      to: "2026-12-25T05:00:00.000Z",
    });
    expect(localDayRange("2026-12-24", "2026-12-24", "Asia/Kolkata")).toEqual({
      from: "2026-12-23T18:30:00.000Z",
      to: "2026-12-24T18:30:00.000Z",
    });
  });

  test("a day whose midnight is skipped starts at its first moment", () => {
    // Chile moves to summer time at midnight: 6 September 2026 starts at 01:00.
    expect(localDayRange("2026-09-06", "2026-09-06", "America/Santiago")?.from).toBe(
      "2026-09-06T04:00:00.000Z"
    );
  });

  test("without a zone it counts the runtime's days", () => {
    expect(localDayRange("2026-12-24", "2026-12-24")).toEqual({
      from: new Date(2026, 11, 24).toISOString(),
      to: new Date(2026, 11, 25).toISOString(),
    });
  });

  test("a value that is not a day gives null", () => {
    expect(localDayRange("2026-02-30", "2026-03-01", "UTC")).toBeNull();
    expect(localDayRange("2026-03-01", "", "UTC")).toBeNull();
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

describe("formatDateOnlyRange", () => {
  test("names what both days share once, in the order of the language", () => {
    expect(formatDateOnlyRange("2026-12-21", "2026-12-25", "en")).toBe("December 21 – 25, 2026");
    expect(formatDateOnlyRange("2026-12-21", "2026-12-25", "nl")).toBe("21–25 december 2026");
    expect(formatDateOnlyRange("2026-12-28", "2027-01-01", "tr")).toBe(
      "28 Aralık 2026 – 1 Ocak 2027"
    );
  });

  test("gives the same text on a runtime that puts thin spaces around the dash", () => {
    const thin = spyOn(Intl.DateTimeFormat.prototype, "formatRange").mockReturnValue(
      "December 21\u2009–\u200925, 2026"
    );
    const text: string = formatDateOnlyRange("2026-12-21", "2026-12-25", "en");
    thin.mockRestore();
    expect(text).toBe("December 21 – 25, 2026");
  });

  test("a value that is not a day stays visible", () => {
    const warning = spyOn(console, "warn").mockImplementation(() => undefined);
    expect(formatDateOnlyRange("soon", "2026-12-25", "en")).toBe("soon - 2026-12-25");
    expect(warning).toHaveBeenCalledTimes(1);
    warning.mockRestore();
  });
});

describe("mondayOfDateOnly", () => {
  test("is the Monday of the same week, also for a Sunday and across the year", () => {
    expect(mondayOfDateOnly("2026-12-21")).toBe("2026-12-21");
    expect(mondayOfDateOnly("2026-12-27")).toBe("2026-12-21");
    expect(mondayOfDateOnly("2027-01-01")).toBe("2026-12-28");
  });

  test("a value that is not a day gives an empty string", () => {
    expect(mondayOfDateOnly("2026-02-30")).toBe("");
  });
});

describe("isoWeekOfDateOnly", () => {
  test("is the ISO number, which can belong to the other year", () => {
    expect(isoWeekOfDateOnly("2026-12-21")).toBe(52);
    expect(isoWeekOfDateOnly("2026-12-28")).toBe(53);
    expect(isoWeekOfDateOnly("2027-01-03")).toBe(53);
    expect(isoWeekOfDateOnly("2027-01-04")).toBe(1);
    expect(isoWeekOfDateOnly("2024-12-30")).toBe(1);
  });

  test("a value that is not a day has no week", () => {
    expect(isoWeekOfDateOnly("2026-13-01")).toBeNull();
  });
});

describe("formatDateOnlyWeekday", () => {
  test("shows the weekday and the day in the locale", () => {
    expect(formatDateOnlyWeekday("2026-12-21", "en")).toBe("21 Mon");
    expect(formatDateOnlyWeekday("2026-12-21", "nl")).toBe("ma 21");
  });

  test("returns a value that is not a day unchanged, with a warning", () => {
    const warn = spyOn(console, "warn").mockImplementation(() => {});
    expect(formatDateOnlyWeekday("soon", "en")).toBe("soon");
    expect(warn).toHaveBeenCalledTimes(1);
    warn.mockRestore();
  });
});

describe("formatDateOnlyLong", () => {
  test("shows the day in full with its weekday, in the locale", () => {
    expect(formatDateOnlyLong("2026-12-29", "en")).toBe("Tuesday, December 29, 2026");
    expect(formatDateOnlyLong("2026-12-29", "nl")).toBe("dinsdag 29 december 2026");
  });

  test("returns a value that is not a day unchanged, with a warning", () => {
    const warn = spyOn(console, "warn").mockImplementation(() => undefined);
    expect(formatDateOnlyLong("soon", "en")).toBe("soon");
    expect(warn).toHaveBeenCalledTimes(1);
    warn.mockRestore();
  });
});
