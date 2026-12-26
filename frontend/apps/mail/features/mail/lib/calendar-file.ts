import type { MailFile } from "../schemas";

/** The name the API gives a file that came without one. */
const NAME_OF_NAMELESS_FILE = "attachment";

/** A calendar file is a few kilobytes; a larger one is not read just to learn its state. */
const LARGEST_READ_BYTES = 1024 * 1024;

/** Whether a file of a mail is a calendar file (iCalendar), as an invitation brings it. */
export function isCalendarFile({ name, contentType }: Pick<MailFile, "name" | "contentType">) {
  const type = contentType.toLowerCase();
  return (
    type.startsWith("text/calendar") ||
    type.startsWith("application/ics") ||
    name.toLowerCase().endsWith(".ics")
  );
}

/**
 * The name to show and to save a file under. A calendar file without a name of
 * its own is called by what it is, so the user does not see the word "attachment".
 */
export function shownFileName(file: MailFile, invitationFileName: string): string {
  const isNameless = file.name === "" || file.name === NAME_OF_NAMELESS_FILE;
  return isNameless && isCalendarFile(file) ? invitationFileName : file.name;
}

/** The calendar file worth reading for the state of its event: small enough, and the first one. */
export function calendarFileOf<File extends MailFile & { size: number }>(
  files: readonly File[]
): File | null {
  return files.find((file) => isCalendarFile(file) && file.size <= LARGEST_READ_BYTES) ?? null;
}

/** Folded lines of a calendar file go on after a line break with a space or a tab (RFC 5545 3.1). */
const FOLDED_LINE_BREAK = /\r?\n[ \t]/g;

/** A property line by its name, with or without parameters (`RECURRENCE-ID;TZID=...:`). */
const propertyLine = (name: string, value = "") =>
  new RegExp(`^${name}(;[^:\\r\\n]*)?:${value}`, "im");

const CANCEL_METHOD = propertyLine("METHOD", "CANCEL\\s*$");
const CANCELLED_STATUS = propertyLine("STATUS", "CANCELLED\\s*$");
const RECURRENCE_ID = propertyLine("RECURRENCE-ID");
const EVENT_BLOCK = /^BEGIN:VEVENT\s*$([\s\S]*?)^END:VEVENT\s*$/gim;

/**
 * Whether a calendar file takes its whole event back. The organizer sends a
 * cancel with `METHOD:CANCEL`, and an event can say `STATUS:CANCELLED` itself.
 * A cancel or a cancelled event that carries a `RECURRENCE-ID` takes back only
 * one occurrence of a series that goes on, so it does not count: the user would
 * otherwise read that a running series has ended.
 */
export function isCancelledCalendar(text: string): boolean {
  const unfolded = text.replace(FOLDED_LINE_BREAK, "");
  const isCancel = CANCEL_METHOD.test(unfolded);
  const events = [...unfolded.matchAll(EVENT_BLOCK)].map((match) => match[1] ?? "");
  return events.some(
    (event) => !RECURRENCE_ID.test(event) && (isCancel || CANCELLED_STATUS.test(event))
  );
}
