import { addDaysToDateOnly } from "@oba/shared/lib/date-only";

const DAY_MS = 24 * 60 * 60 * 1000;

/** The Monday of the week a calendar day (`YYYY-MM-DD`) is in. */
export function mondayOf(day: string): string {
  const daysSinceMonday = (new Date(day).getUTCDay() + 6) % 7;
  return addDaysToDateOnly(day, -daysSinceMonday);
}

/** The ISO week number of a Monday; week 1 is the week that holds 4 January. */
export function weekNumberOf(monday: string): number {
  const thursday = new Date(addDaysToDateOnly(monday, 3));
  const firstMonday = mondayOf(`${thursday.getUTCFullYear()}-01-04`);
  return Math.round((Date.parse(monday) - Date.parse(firstMonday)) / (7 * DAY_MS)) + 1;
}

/** The days a week shows: Monday to Friday, and the weekend up to its last day with an event. */
export function daysOfWeek(monday: string, eventDays: readonly string[]): string[] {
  const days = Array.from({ length: 7 }, (_, index) => addDaysToDateOnly(monday, index));
  const last = Math.max(4, ...eventDays.map((day) => days.indexOf(day)));
  return days.slice(0, last + 1);
}

/** A time of day such as "15:30" in hours, 15.5. */
export function hoursOf(time: string): number {
  const [hours = 0, minutes = 0] = time.split(":").map(Number);
  return hours + minutes / 60;
}
