import { describe, expect, test } from "bun:test";
import { timedEvent } from "../__tests__/sample-events";
import { calendarEventSchema } from ".";

const invited = (invitation: Record<string, unknown>) => ({
  ...timedEvent("e1", "Planning", "2026-12-28T08:00:00Z", "2026-12-28T09:00:00Z"),
  invitation,
});

describe("an event as the calendar API sends it", () => {
  test("reads an invitation with only its answer, without the mail it came in", () => {
    const event = calendarEventSchema.parse(invited({ answer: null }));
    expect(event.invitation).toEqual({ answer: null, mailId: null });
  });

  test("reads accepted and declined, and refuses an answer an invitation cannot have", () => {
    expect(calendarEventSchema.parse(invited({ answer: "accepted" })).invitation?.answer).toBe(
      "accepted"
    );
    expect(calendarEventSchema.parse(invited({ answer: "declined" })).invitation?.answer).toBe(
      "declined"
    );
    expect(calendarEventSchema.safeParse(invited({ answer: "replied" })).success).toBe(false);
  });

  test("reads an event without a place name or join link as having neither", () => {
    const event = calendarEventSchema.parse(invited({ answer: null }));
    expect(event.placeName).toBeNull();
    expect(event.joinUrl).toBeNull();
  });

  test("keeps only a join link that is https", () => {
    const joinUrl = (url: string) =>
      calendarEventSchema.parse({ ...invited({ answer: null }), joinUrl: url }).joinUrl;
    expect(joinUrl("https://meet.example.com/planning")).toBe("https://meet.example.com/planning");
    expect(joinUrl("http://meet.example.com/planning")).toBeNull();
    expect(joinUrl("javascript:alert(1)")).toBeNull();
    expect(joinUrl("not a link")).toBeNull();
  });
});
