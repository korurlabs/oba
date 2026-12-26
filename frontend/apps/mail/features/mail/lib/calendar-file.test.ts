import { describe, expect, test } from "bun:test";
import {
  calendarFileOf,
  isCalendarFile,
  isCancelledCalendar,
  shownFileName,
} from "./calendar-file";

const file = (name: string, contentType: string, size = 900) => ({
  id: name,
  name,
  contentType,
  size,
});

describe("a calendar file", () => {
  test.each([
    ["by its type", file("attachment", "text/calendar; method=CANCEL"), true],
    ["by the other type", file("attachment", "application/ics"), true],
    ["by its name", file("Meeting.ICS", "application/octet-stream"), true],
    ["not a document", file("Board approval.pdf", "application/pdf"), false],
  ] as const)("is known %s", (_, candidate, expected) => {
    expect(isCalendarFile(candidate)).toBe(expected);
  });

  test("without a name of its own is called an invitation, and every other file keeps its name", () => {
    expect(shownFileName(file("attachment", "text/calendar"), "Invitation.ics")).toBe(
      "Invitation.ics"
    );
    expect(shownFileName(file("", "text/calendar"), "Invitation.ics")).toBe("Invitation.ics");
    expect(shownFileName(file("call.ics", "text/calendar"), "Invitation.ics")).toBe("call.ics");
    expect(shownFileName(file("attachment", "application/pdf"), "Invitation.ics")).toBe(
      "attachment"
    );
  });

  test("is read only when it is small", () => {
    const large = file("big.ics", "text/calendar", 2 * 1024 * 1024);
    const small = file("small.ics", "text/calendar");
    expect(calendarFileOf([file("a.pdf", "application/pdf"), large, small])).toBe(small);
    expect(calendarFileOf([large])).toBeNull();
  });

  const calendar = (method: string, ...events: string[]) =>
    [
      "BEGIN:VCALENDAR",
      `METHOD:${method}`,
      ...events.map((event) => `BEGIN:VEVENT\r\nUID:call-1\r\n${event}END:VEVENT`),
      "END:VCALENDAR",
      "",
    ].join("\r\n");
  const occurrence = "RECURRENCE-ID;TZID=Europe/Amsterdam:20261229T150000\r\n";

  test.each([
    ["a cancel of the organizer", calendar("CANCEL", "SEQUENCE:2\r\n"), true],
    ["a cancelled event", "BEGIN:VEVENT\nstatus:cancelled\nEND:VEVENT", true],
    ["an invitation", calendar("REQUEST", "STATUS:CONFIRMED\r\n"), false],
    ["a word in the notes", calendar("REQUEST", "DESCRIPTION:a\r\n METHOD:CANCEL\r\n"), false],
    ["a cancel of one occurrence", calendar("CANCEL", occurrence + "STATUS:CANCELLED\r\n"), false],
    [
      "a series that goes on with one occurrence cancelled",
      calendar(
        "REQUEST",
        "RRULE:FREQ=WEEKLY\r\nSTATUS:CONFIRMED\r\n",
        occurrence + "STATUS:CANCELLED\r\n"
      ),
      false,
    ],
    [
      "a series cancelled as a whole beside its occurrences",
      calendar("REQUEST", "RRULE:FREQ=WEEKLY\r\nSTATUS:CANCELLED\r\n", occurrence),
      true,
    ],
  ] as const)("tells %s", (_, text, expected) => {
    expect(isCancelledCalendar(text)).toBe(expected);
  });
});
