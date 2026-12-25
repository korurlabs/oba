import { addDaysToDateOnly, parseDateOnly } from "@oba/shared/lib/date-only";
import type { UseDateFormat } from "@oba/shared/libs/i18n/use-date-format";
import type { EventTime } from "@/lib/event-time";
import type { CalendarEvent } from "../schemas";

/** The first and the last calendar day of an event, `YYYY-MM-DD`, which compare as text. */
export type DaySpan = { first: string; last: string };

type ViewerClock = Pick<UseDateFormat, "dayKey" | "hoursOfDay">;

/** The viewer's days an event is on. One that ends at midnight does not reach into that day. */
export function daysOfEvent(time: EventTime, { dayKey, hoursOfDay }: ViewerClock): DaySpan {
  if (time.isAllDay) return { first: time.startDate, last: time.endDate };
  const [first, last] = [dayKey(time.startsAt), dayKey(time.endsAt)];
  const endsAtMidnight = last > first && hoursOfDay(time.endsAt) === 0;
  return { first, last: endsAtMidnight ? addDaysToDateOnly(last, -1) : last };
}

export function isOnDay({ first, last }: DaySpan, day: string): boolean {
  return first <= day && day <= last;
}

/** The moments a week runs between and the zone its days are counted in, as the calendar API asks for them. */
export type WeekPeriod = { from: string; to: string; timeZone: string };

/**
 * The week from its Monday in the browser's zone: from the start of Monday up to
 * the start of the next Monday, which is no part of it. Only the browser knows
 * when the viewer's day begins; the zone tells the server on which days an
 * event of whole days falls.
 */
export function weekPeriod(monday: string): WeekPeriod {
  const start = parseDateOnly(monday);
  const end = parseDateOnly(addDaysToDateOnly(monday, 7));
  if (!start || !end) throw new Error(`Not a day: ${monday}`);
  const { timeZone } = Intl.DateTimeFormat().resolvedOptions();
  return { from: start.toISOString(), to: end.toISOString(), timeZone };
}

/** The days a week shows: Monday to Friday, and the weekend up to its last day with an event. */
export function daysOfWeek(monday: string, spans: readonly DaySpan[]): string[] {
  const days = Array.from({ length: 7 }, (_, index) => addDaysToDateOnly(monday, index));
  const isUsed = (day: string) => spans.some((span) => isOnDay(span, day));
  const last = Math.max(4, ...days.map((day, index) => (isUsed(day) ? index : 0)));
  return days.slice(0, last + 1);
}

type TimedEvent = Extract<CalendarEvent, { isAllDay: false }>;

/** An event in the column of one day, from and to in hours. */
export type PlacedEvent = {
  event: TimedEvent;
  start: number;
  end: number;
  /** Which of the lanes beside each other it has, from 0. */
  lane: number;
  laneCount: number;
};

/** The height every event keeps so its title can be read, in hours. */
export const SHORTEST_EVENT = 0.4;

/**
 * The timed events of one day at their hours. Events at the same time stand
 * beside each other in lanes, and one that runs past midnight is drawn on each
 * of its days.
 */
export function placeEvents(
  events: readonly CalendarEvent[],
  day: string,
  clock: ViewerClock
): PlacedEvent[] {
  const pieces = events
    .flatMap((event) => {
      const span = daysOfEvent(event, clock);
      if (event.isAllDay || !isOnDay(span, day)) return [];
      const start = clock.dayKey(event.startsAt) === day ? clock.hoursOfDay(event.startsAt) : 0;
      const end = clock.dayKey(event.endsAt) === day ? clock.hoursOfDay(event.endsAt) : 24;
      return { event, start, end };
    })
    .sort((a, b) => a.start - b.start || b.end - a.end);

  const placed: PlacedEvent[] = [];
  /** The events that overlap each other, directly or through another one. */
  let group: PlacedEvent[] = [];
  let laneEnds: number[] = [];
  for (const { event, start, end } of pieces) {
    if (laneEnds.every((laneEnd) => laneEnd <= start)) [group, laneEnds] = [[], []];
    const free = laneEnds.findIndex((laneEnd) => laneEnd <= start);
    const lane = free === -1 ? laneEnds.length : free;
    laneEnds[lane] = Math.max(end, start + SHORTEST_EVENT);
    const piece = { event, start, end, lane, laneCount: 1 };
    group.push(piece);
    placed.push(piece);
    for (const member of group) member.laneCount = laneEnds.length;
  }
  return placed;
}
