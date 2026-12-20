import { describe, expect, test } from "bun:test";
import { createTranslator, type Messages } from "next-intl";

import en from "@/locales/en.json";

import { ageText, exactDateTimeText } from "./format-time";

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
