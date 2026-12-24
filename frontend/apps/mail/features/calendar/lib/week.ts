import { addDaysToDateOnly } from "@oba/shared/lib/date-only";

/** The days a week shows: Monday to Friday, and the weekend up to its last day with an event. */
export function daysOfWeek(monday: string, eventDays: readonly string[]): string[] {
  const days = Array.from({ length: 7 }, (_, index) => addDaysToDateOnly(monday, index));
  const last = Math.max(4, ...eventDays.map((day) => days.indexOf(day)));
  return days.slice(0, last + 1);
}
