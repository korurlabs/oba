import { describe, expect, test } from "bun:test";
import { formatRelativeTime, relativeTimeParts } from "./relative-time";

const NOW = new Date("2026-12-05T12:00:00Z");
const ago = (ms: number) => new Date(NOW.getTime() - ms).toISOString();
const MINUTE = 60_000;
const HOUR = 60 * MINUTE;
const DAY = 24 * HOUR;

describe("relativeTimeParts", () => {
  test("picks the largest unit that fits and rounds toward zero", () => {
    expect(relativeTimeParts(ago(30_000), NOW)).toEqual({ value: 0, unit: "second" });
    expect(relativeTimeParts(ago(5 * MINUTE), NOW)).toEqual({ value: -5, unit: "minute" });
    expect(relativeTimeParts(ago(59 * MINUTE), NOW)).toEqual({ value: -59, unit: "minute" });
    expect(relativeTimeParts(ago(3 * HOUR + 50 * MINUTE), NOW)).toEqual({
      value: -3,
      unit: "hour",
    });
    expect(relativeTimeParts(ago(2 * DAY), NOW)).toEqual({ value: -2, unit: "day" });
    expect(relativeTimeParts(ago(45 * DAY), NOW)).toEqual({ value: -1, unit: "month" });
    expect(relativeTimeParts(ago(400 * DAY), NOW)).toEqual({ value: -1, unit: "year" });
  });

  test("gives a positive value for the future and null for a value that is not an instant", () => {
    expect(relativeTimeParts(new Date(NOW.getTime() + 2 * HOUR), NOW)).toEqual({
      value: 2,
      unit: "hour",
    });
    expect(relativeTimeParts("yesterday", NOW)).toBeNull();
  });
});

describe("formatRelativeTime", () => {
  test("spells the time in the viewer's locale", () => {
    expect(formatRelativeTime(ago(3 * HOUR), NOW, "en")).toBe("3 hours ago");
    expect(formatRelativeTime(ago(3 * HOUR), NOW, "nl")).toBe("3 uur geleden");
    expect(formatRelativeTime(ago(3 * HOUR), NOW, "tr")).toBe("3 saat önce");
    expect(formatRelativeTime(ago(DAY), NOW, "en")).toBe("yesterday");
    expect(formatRelativeTime(ago(10_000), NOW, "en")).toBe("now");
  });

  test("shows a value that is not an instant as it came", () => {
    expect(formatRelativeTime("soon", NOW, "en")).toBe("soon");
  });
});
