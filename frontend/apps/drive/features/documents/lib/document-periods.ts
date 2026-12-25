import { addDaysToDateOnly } from "@oba/shared/lib/date-only";

/** When a run of rows last changed, as the heading above it names it. */
export type DocumentPeriod =
  | { kind: "thisWeek" }
  /** Before this week, in the month that is still running. */
  | { kind: "thisMonth"; month: string }
  /** A month gone by; `month` is `YYYY-MM`. */
  | { kind: "month"; month: string };

/** The Monday of the week a `YYYY-MM-DD` day falls in. */
function weekStart(day: string): string {
  // Read as a UTC date, so the weekday is that of the day itself in every zone.
  const sinceMonday = (new Date(`${day}T00:00:00Z`).getUTCDay() + 6) % 7;
  return addDaysToDateOnly(day, -sinceMonday) || day;
}

/** The period of a day, both given as the viewer's `YYYY-MM-DD` calendar days. */
export function documentPeriod(day: string, today: string): DocumentPeriod {
  if (day >= weekStart(today)) return { kind: "thisWeek" };
  const month = day.slice(0, 7);
  return { kind: month === today.slice(0, 7) ? "thisMonth" : "month", month };
}

function periodKey(period: DocumentPeriod): string {
  return period.kind === "thisWeek" ? period.kind : period.month + period.kind;
}

/**
 * Splits a list that is sorted by last change into runs of the same period,
 * keeping its order, so the groups never disagree with the server's sorting.
 */
export function groupByPeriod<T>(
  items: readonly T[],
  dayOf: (item: T) => string,
  today: string
): { key: string; period: DocumentPeriod; items: T[] }[] {
  const groups: { key: string; period: DocumentPeriod; items: T[] }[] = [];
  for (const item of items) {
    const period = documentPeriod(dayOf(item), today);
    const key = periodKey(period);
    const last = groups[groups.length - 1];
    if (last?.key === key) last.items.push(item);
    else groups.push({ key, period, items: [item] });
  }
  return groups;
}
