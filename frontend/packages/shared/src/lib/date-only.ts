// Calendar days (`YYYY-MM-DD`) on the viewer's own calendar, shared by the Oba
// web apps.
//
// No date library and no React: the only import is the sibling
// `format-instant`, which has none, so a plain function, a server module and a
// client component can all call these functions.
//
// A day the user picks is a calendar day, not an instant. Every function here
// reads and builds it from the local date fields, so a viewer east or west of
// UTC never sees it shift. `new Date("2026-11-04")` reads UTC midnight and
// shows 3 November west of UTC, and a zone-aware formatter renders in UTC until
// hydration, which shows local midnight as the day before east of UTC.

import { formatInstant } from "./format-instant";

const DATE_ONLY_PATTERN: RegExp = /^(\d{4})-(\d{2})-(\d{2})$/;

interface DayFields {
  year: number;
  /** 1 to 12. */
  month: number;
  day: number;
}

function pad(value: number, length: number): string {
  return String(value).padStart(length, "0");
}

function formatDayFields(fields: DayFields): string {
  return `${pad(fields.year, 4)}-${pad(fields.month, 2)}-${pad(fields.day, 2)}`;
}

/**
 * Reads the fields of a `YYYY-MM-DD` value, or null when it is not a real day
 * (`2026-02-30`, `2026-13-01`, free text).
 *
 * The check runs in UTC because UTC has no daylight saving gap, so only the
 * calendar decides; `setUTCFullYear` keeps years below 100, which `Date.UTC`
 * would map to 19xx.
 */
function parseDayFields(value: string | null | undefined): DayFields | null {
  const match: RegExpExecArray | null = DATE_ONLY_PATTERN.exec(value ?? "");
  if (!match) return null;
  const fields: DayFields = {
    year: Number(match[1]),
    month: Number(match[2]),
    day: Number(match[3]),
  };
  const probe: Date = new Date(0);
  probe.setUTCFullYear(fields.year, fields.month - 1, fields.day);
  // An impossible day rolls over into the next month, so a round trip that
  // changes any field means the value was not a day.
  if (
    probe.getUTCFullYear() !== fields.year ||
    probe.getUTCMonth() !== fields.month - 1 ||
    probe.getUTCDate() !== fields.day
  ) {
    return null;
  }
  return fields;
}

/** Pure calendar arithmetic, in UTC so that no daylight saving change skews it. */
function shiftDayFields(fields: DayFields, days: number): DayFields {
  const shifted: Date = new Date(0);
  shifted.setUTCFullYear(fields.year, fields.month - 1, fields.day + days);
  return {
    year: shifted.getUTCFullYear(),
    month: shifted.getUTCMonth() + 1,
    day: shifted.getUTCDate(),
  };
}

/**
 * The local moment of a time of day on a calendar day. On a day whose local
 * midnight does not exist (a daylight saving change at midnight) the runtime
 * moves 00:00 forward to the first moment the day has.
 */
function localMoment(
  fields: DayFields,
  hours: number,
  minutes: number,
  seconds: number,
  ms: number
): Date {
  const date: Date = new Date(2000, 0, 1);
  date.setFullYear(fields.year, fields.month - 1, fields.day);
  date.setHours(hours, minutes, seconds, ms);
  return date;
}

/** UTC midnight of a calendar day: the one moment that is this day in UTC everywhere. */
function utcMidnight(fields: DayFields): Date {
  const date: Date = new Date(0);
  date.setUTCFullYear(fields.year, fields.month - 1, fields.day);
  return date;
}

/**
 * The `YYYY-MM-DD` of a date on the viewer's own calendar (its local fields).
 * Returns an empty string for an invalid `Date`.
 */
export function toDateOnly(date: Date): string {
  if (Number.isNaN(date.getTime())) return "";
  return formatDayFields({
    year: date.getFullYear(),
    month: date.getMonth() + 1,
    day: date.getDate(),
  });
}

/**
 * Local midnight of a `YYYY-MM-DD` value, or null for an empty value or a day
 * that does not exist. Never `new Date("2026-11-04")`, which reads UTC midnight
 * and is the previous day for every viewer west of UTC.
 */
export function parseDateOnly(value: string | null | undefined): Date | null {
  const fields: DayFields | null = parseDayFields(value);
  return fields ? localMoment(fields, 0, 0, 0, 0) : null;
}

/** Today on the viewer's own calendar, which differs from the UTC day for part of every day. */
export function todayDateOnly(now: Date = new Date()): string {
  return toDateOnly(now);
}

/**
 * The calendar day `days` after (or before, when negative) a `YYYY-MM-DD`
 * value. Returns an empty string for a value that is not a day.
 */
export function addDaysToDateOnly(value: string, days: number): string {
  const fields: DayFields | null = parseDayFields(value);
  if (!fields) return "";
  return formatDayFields(shiftDayFields(fields, days));
}

/**
 * The Monday of the week a `YYYY-MM-DD` value is in, for weeks that start on
 * Monday (ISO 8601). Returns an empty string for a value that is not a day.
 */
export function mondayOfDateOnly(value: string): string {
  const fields: DayFields | null = parseDayFields(value);
  if (!fields) return "";
  const daysSinceMonday: number = (utcMidnight(fields).getUTCDay() + 6) % 7;
  return formatDayFields(shiftDayFields(fields, -daysSinceMonday));
}

/**
 * The ISO 8601 week number of a `YYYY-MM-DD` value: week 1 holds 4 January, so
 * the first or last days of a year can belong to a week of the other year.
 * Returns null for a value that is not a day.
 */
export function isoWeekOfDateOnly(value: string): number | null {
  const monday: DayFields | null = parseDayFields(mondayOfDateOnly(value));
  if (!monday) return null;
  // The Thursday decides which year the week counts for.
  const thursday: DayFields = shiftDayFields(monday, 3);
  const newYear: DayFields = { year: thursday.year, month: 1, day: 1 };
  const dayOfYear: number =
    (utcMidnight(thursday).getTime() - utcMidnight(newYear).getTime()) / (24 * 60 * 60 * 1000);
  return Math.floor(dayOfYear / 7) + 1;
}

/**
 * The end of a calendar day (23:59:59.999 local) as a UTC instant with `Z`: a
 * day picked for an instant field such as an expiry, which reads back as that
 * day for the viewer. Returns an empty string for a value that is not a day.
 */
export function endOfLocalDayIso(value: string): string {
  const fields: DayFields | null = parseDayFields(value);
  return fields ? localMoment(fields, 23, 59, 59, 999).toISOString() : "";
}

/** A range of instants for a filter on an instant field: `from` inclusive, `to` exclusive. */
export interface InstantRange {
  from: string;
  to: string;
}

const HOUR_MS: number = 60 * 60 * 1000;

interface WallClock extends DayFields {
  hours: number;
  minutes: number;
}

/** The calendar day and the time of an instant on the wall clock of an IANA zone. */
function zoneFields(instant: Date, timeZone: string): WallClock {
  const parts: Intl.DateTimeFormatPart[] = new Intl.DateTimeFormat("en-US", {
    timeZone,
    year: "numeric",
    month: "numeric",
    day: "numeric",
    hour: "numeric",
    minute: "numeric",
    hourCycle: "h23",
  }).formatToParts(instant);
  const part = (type: Intl.DateTimeFormatPartTypes): number =>
    Number(parts.find((item: Intl.DateTimeFormatPart) => item.type === type)?.value);
  return {
    year: part("year"),
    month: part("month"),
    day: part("day"),
    hours: part("hour"),
    minutes: part("minute"),
  };
}

/** How far a zone's wall clock is ahead of UTC at an instant on a whole minute. */
function zoneOffsetMs(instant: Date, timeZone: string): number {
  const wall: WallClock = zoneFields(instant, timeZone);
  const wallAsUtc: number = utcMidnight(wall).getTime() + (wall.hours * 60 + wall.minutes) * 60_000;
  return wallAsUtc - instant.getTime();
}

/**
 * The first moment of a calendar day in an IANA zone. The day starts within 14
 * hours before or 12 after its UTC midnight, and a zone changes its offset at
 * most once in that window, so the zone's offset 14 hours before and after UTC
 * midnight includes the one in force when the day starts. A wrong offset gives
 * a moment on the day before or a later one, so the earliest moment that falls
 * on the day is its start, also when a change skips local midnight.
 */
function startOfZoneDay(fields: DayFields, timeZone: string): Date {
  const midnight: number = utcMidnight(fields).getTime();
  const offsets: number[] = [
    zoneOffsetMs(new Date(midnight - 14 * HOUR_MS), timeZone),
    zoneOffsetMs(new Date(midnight + 14 * HOUR_MS), timeZone),
  ];
  const onDay: number[] = offsets
    .map((offset: number) => midnight - offset)
    .filter((moment: number) => {
      const wall: DayFields = zoneFields(new Date(moment), timeZone);
      return wall.year === fields.year && wall.month === fields.month && wall.day === fields.day;
    });
  return new Date(Math.min(...onDay));
}

/**
 * The instants a range of calendar days runs between in the viewer's zone:
 * from the start of `from` up to the start of the day after `to`, which is no
 * part of it, as UTC with `Z`. A filter on an instant field compares with
 * `>= from` and `< to`, so a day that a change to summer time shortens counts
 * exactly its own hours. `timeZone` is an IANA name and defaults to the
 * runtime's zone, the browser's in a client. Returns null when either value is
 * not a day.
 */
export function localDayRange(
  from: string,
  to: string,
  timeZone: string = Intl.DateTimeFormat().resolvedOptions().timeZone
): InstantRange | null {
  const first: DayFields | null = parseDayFields(from);
  const last: DayFields | null = parseDayFields(to);
  if (!first || !last) return null;
  return {
    from: startOfZoneDay(first, timeZone).toISOString(),
    to: startOfZoneDay(shiftDayFields(last, 1), timeZone).toISOString(),
  };
}

/**
 * The calendar day `months` after (or before, when negative) a `YYYY-MM-DD`
 * value. A day the target month lacks becomes its last day (31 January plus
 * one month is 28 or 29 February), as the backend's calendar counts it, so a
 * limit such as "at most 24 months later" agrees on both sides. Returns an
 * empty string for a value that is not a day.
 */
export function addMonthsToDateOnly(value: string, months: number): string {
  const fields: DayFields | null = parseDayFields(value);
  if (!fields) return "";
  const monthIndex: number = fields.year * 12 + (fields.month - 1) + months;
  const year: number = Math.floor(monthIndex / 12);
  const month: number = monthIndex - year * 12 + 1;
  const lastDay: Date = new Date(0);
  lastDay.setUTCFullYear(year, month, 0);
  return formatDayFields({ year, month, day: Math.min(fields.day, lastDay.getUTCDate()) });
}

/**
 * The UTC calendar day of `now`. The backend judges milestone health and the
 * home deadline window on the UTC day, so text shown next to that health uses
 * this day to agree with it for every viewer.
 */
export function utcTodayDateOnly(now: Date = new Date()): string {
  return formatDayFields({
    year: now.getUTCFullYear(),
    month: now.getUTCMonth() + 1,
    day: now.getUTCDate(),
  });
}

/**
 * Shows a calendar day in the locale's medium date ("Nov 4, 2026",
 * "4 nov 2026"), the same day for every viewer and on the server: it formats
 * the UTC midnight of the day in UTC, so no zone can move it.
 *
 * A value that is not `YYYY-MM-DD` is returned unchanged with a warning, so a
 * malformed field stays visible and the cause is recorded.
 */
export function formatDateOnly(value: string, locale: string): string {
  const fields: DayFields | null = parseDayFields(value);
  if (!fields) {
    console.warn("[formatDateOnly] value is not a YYYY-MM-DD day", value);
    return value;
  }
  return formatInstant(utcMidnight(fields), "date", { locale, timeZone: "UTC" }) ?? value;
}

/**
 * Shows a range of calendar days with the parts both days share named once
 * ("December 21 – 25, 2026"), the same days for every viewer and on the server.
 *
 * The runtimes disagree about the space around the dash: Node puts a thin space
 * (U+2009) there and Chromium a normal one. React compares the server's text
 * with the browser's and reports a hydration error for that one character, so
 * both get the normal space.
 *
 * With a value that is not `YYYY-MM-DD` both values are returned unchanged
 * with a warning, as `formatDateOnly` does for one.
 */
export function formatDateOnlyRange(from: string, to: string, locale: string): string {
  const first: DayFields | null = parseDayFields(from);
  const last: DayFields | null = parseDayFields(to);
  if (!first || !last) {
    console.warn("[formatDateOnlyRange] value is not a YYYY-MM-DD day", from, to);
    return `${from} - ${to}`;
  }
  return new Intl.DateTimeFormat(locale, {
    day: "numeric",
    month: "long",
    year: "numeric",
    timeZone: "UTC",
  })
    .formatRange(utcMidnight(first), utcMidnight(last))
    .replaceAll("\u2009", " ");
}

/**
 * Shows a calendar day as the head of a calendar column, its short weekday and
 * its number ("21 Mon", "ma 21"), the same day for every viewer and on the server. A
 * value that is not `YYYY-MM-DD` is returned unchanged with a warning.
 */
export function formatDateOnlyWeekday(value: string, locale: string): string {
  const fields: DayFields | null = parseDayFields(value);
  if (!fields) {
    console.warn("[formatDateOnlyWeekday] value is not a YYYY-MM-DD day", value);
    return value;
  }
  return new Intl.DateTimeFormat(locale, {
    weekday: "short",
    day: "numeric",
    timeZone: "UTC",
  }).format(utcMidnight(fields));
}

/**
 * Shows a calendar day in full with its weekday ("Tuesday, December 29, 2026",
 * "dinsdag 29 december 2026"), the same day for every viewer and on the server.
 * A value that is not `YYYY-MM-DD` is returned unchanged with a warning. On the
 * web, use the one of `useDateFormat`: it gives the locale the browser's region,
 * as a day with hours has it, so both read alike.
 */
export function formatDateOnlyLong(value: string, locale: string): string {
  const fields: DayFields | null = parseDayFields(value);
  if (!fields) {
    console.warn("[formatDateOnlyLong] value is not a YYYY-MM-DD day", value);
    return value;
  }
  return new Intl.DateTimeFormat(locale, {
    weekday: "long",
    day: "numeric",
    month: "long",
    year: "numeric",
    timeZone: "UTC",
  }).format(utcMidnight(fields));
}
