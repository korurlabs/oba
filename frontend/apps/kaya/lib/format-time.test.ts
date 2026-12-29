import { describe, expect, test } from "bun:test";
import { createTranslator, type Messages } from "next-intl";

import en from "@/locales/en.json";

import { ageText, exactDateTimeText, nextTimeOfDayUtc, zoneName } from "./format-time";

const messages: Messages = en;
const t = createTranslator({ locale: "en", messages, namespace: "time" });

const NOW = Date.parse("2026-12-01T12:00:00Z");
const AT = "2026-10-23T11:30:05Z";

describe("ageText", () => {
  /** An age reads in the largest whole unit, and a missing time reads as never. */
  test("reads the age in minutes, hours or days", () => {
    expect(ageText(t, "2026-12-01T11:59:30Z", NOW)).toBe("just now");
    expect(ageText(t, "2026-12-01T11:55:00Z", NOW)).toBe("5 min ago");
    expect(ageText(t, "2026-12-01T09:00:00Z", NOW)).toBe("3 h ago");
    expect(ageText(t, "2026-11-29T12:00:00Z", NOW)).toBe("2 d ago");
    expect(ageText(t, null, NOW)).toBe("Never");
  });
});

describe("exactDateTimeText", () => {
  /**
   * The hover text names the moment to the second and the zone it reads in, so two viewers in
   * different zones each see their own clock with the zone stated.
   */
  test("shows the seconds and names the time zone", () => {
    const utc = exactDateTimeText(t, AT, "UTC");
    expect(utc).toContain("2026");
    expect(utc).toContain("11:30:05");
    expect(utc).toContain("UTC");

    const istanbul = exactDateTimeText(t, AT, "Europe/Istanbul");
    expect(istanbul).toMatch(/(2:30:05|14:30:05)/);
    expect(istanbul).toContain("GMT+3");
  });

  /** A missing time reads as never; a value that is no date is shown as sent, never as "Invalid Date". */
  test("reads a missing time as never and keeps a value that is no date", () => {
    expect(exactDateTimeText(t, null)).toBe("Never");
    expect(exactDateTimeText(t, undefined)).toBe("Never");
    expect(exactDateTimeText(t, "not a date")).toBe("not a date");
  });
});

describe("nextTimeOfDayUtc", () => {
  /** The start time itself still counts for today, and the day is the UTC day, also over a month's end. */
  test.each([
    ["before", "06:30", "2026-12-01T06:29:59.999Z", "2026-12-01T06:30:00.000Z"],
    ["exactly at", "06:30", "2026-12-01T06:30:00.000Z", "2026-12-01T06:30:00.000Z"],
    ["just after", "06:30", "2026-12-01T06:30:00.001Z", "2026-12-02T06:30:00.000Z"],
    [
      "late on the last day of the year",
      "00:15",
      "2026-12-31T23:59:00Z",
      "2027-01-01T00:15:00.000Z",
    ],
    ["just after the UTC day changed", "23:45", "2027-01-01T00:00:00Z", "2027-01-01T23:45:00.000Z"],
  ])("%s the time", (_case, time, now, expected) => {
    expect(nextTimeOfDayUtc(time, Date.parse(now)).toISOString()).toBe(expected);
  });
});

describe("a daily UTC time in the reader's zone", () => {
  /** The clock and the zone name follow the daylight saving that applies at the next due moment, not now. */
  test.each([
    ["UTC", "2026-12-01T00:00:00Z", "06:30", "UTC"],
    ["Europe/Istanbul", "2026-12-01T00:00:00Z", "09:30", "GMT+3"],
    ["America/New_York", "2026-12-01T00:00:00Z", "01:30", "EST"],
    ["America/New_York", "2026-03-07T06:00:00Z", "01:30", "EST"],
    ["America/New_York", "2026-03-07T07:00:00Z", "01:30", "EST"],
    ["America/New_York", "2026-03-08T06:59:00Z", "02:30", "EDT"],
    ["Europe/Berlin", "2026-10-24T07:00:00Z", "07:30", "GMT+1"],
  ])("in %s at %s", (timeZone, now, clock, zone) => {
    const next = nextTimeOfDayUtc("06:30", Date.parse(now));
    const time = { timeZone, hour: "2-digit", minute: "2-digit", hourCycle: "h23" } as const;
    expect(new Intl.DateTimeFormat("en", time).format(next)).toBe(clock);
    expect(zoneName(next, timeZone)).toBe(zone);
  });
});
