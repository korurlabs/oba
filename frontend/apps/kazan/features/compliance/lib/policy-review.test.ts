import { describe, expect, test } from "bun:test";
import { isPolicyReviewDue, utcTodayDateOnly } from "./policy-review";

describe("utcTodayDateOnly", () => {
  test("takes the UTC day, not the viewer's", () => {
    expect(utcTodayDateOnly(new Date("2026-12-08T23:30:00Z"))).toBe("2026-12-08");
    expect(utcTodayDateOnly(new Date("2026-12-09T00:10:00+03:00"))).toBe("2026-12-08");
  });
});

describe("isPolicyReviewDue", () => {
  test("is due on the next review day and after it", () => {
    expect(isPolicyReviewDue("2026-12-08", "2026-12-08")).toBe(true);
    expect(isPolicyReviewDue("2026-11-30", "2026-12-08")).toBe(true);
  });

  test("is not due before the next review day", () => {
    expect(isPolicyReviewDue("2026-12-09", "2026-12-08")).toBe(false);
  });
});
