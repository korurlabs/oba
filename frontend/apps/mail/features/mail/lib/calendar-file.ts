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

/**
 * Whether a calendar file takes its event back: the organizer sends it with
 * `METHOD:CANCEL`, and the event itself can say `STATUS:CANCELLED`.
 */
export function isCancelledCalendar(text: string): boolean {
  return /^METHOD:CANCEL\s*$/im.test(text) || /^STATUS:CANCELLED\s*$/im.test(text);
}
