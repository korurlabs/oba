import { mondayOfDateOnly } from "@oba/shared/lib/date-only";

/**
 * How long ago a file last changed: `thisMonth` is before this week in the
 * month still running, `thisYear` a month gone by of this year.
 */
export type DocumentPeriod = "thisWeek" | "thisMonth" | "thisYear" | "earlier";

/** The period of a day, both given as the viewer's `YYYY-MM-DD` calendar days. */
export function documentPeriod(day: string, today: string): DocumentPeriod {
  if (day >= mondayOfDateOnly(today)) return "thisWeek";
  if (day.slice(0, 7) === today.slice(0, 7)) return "thisMonth";
  return day.slice(0, 4) === today.slice(0, 4) ? "thisYear" : "earlier";
}
