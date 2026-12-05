/*
 * "3 hours ago" for the backup tables. The largest unit that fits is used,
 * and the number is whole, rounded toward zero, so a backup 59 minutes old
 * reads "59 minutes ago", never "1 hour ago". `Intl.RelativeTimeFormat`
 * spells it in the viewer's locale.
 */

const SECOND = 1000;
const MINUTE = 60 * SECOND;
const HOUR = 60 * MINUTE;
const DAY = 24 * HOUR;
const MONTH = 30 * DAY;
const YEAR = 365 * DAY;

const UNITS: readonly [Intl.RelativeTimeFormatUnit, number][] = [
  ["year", YEAR],
  ["month", MONTH],
  ["day", DAY],
  ["hour", HOUR],
  ["minute", MINUTE],
  ["second", SECOND],
];

/**
 * The value and unit of `then` relative to `now`: negative for the past.
 * Null when `then` is not an instant. Under a minute is "now" (0 seconds).
 */
export function relativeTimeParts(
  then: string | Date,
  now: Date
): { value: number; unit: Intl.RelativeTimeFormatUnit } | null {
  const date = then instanceof Date ? then : new Date(then);
  if (Number.isNaN(date.getTime())) return null;
  const diff = date.getTime() - now.getTime();
  const abs = Math.abs(diff);
  if (abs < MINUTE) return { value: 0, unit: "second" };
  for (const [unit, size] of UNITS) {
    if (abs >= size) {
      const value = Math.trunc(diff / size);
      return { value: value === 0 ? 0 : value, unit };
    }
  }
  return { value: 0, unit: "second" };
}

/** `then` relative to `now` in `locale` ("3 hours ago", "3 uur geleden"); the raw value if unreadable. */
export function formatRelativeTime(then: string | Date, now: Date, locale: string): string {
  const parts = relativeTimeParts(then, now);
  if (!parts) return String(then);
  return new Intl.RelativeTimeFormat(locale, { numeric: "auto" }).format(parts.value, parts.unit);
}
