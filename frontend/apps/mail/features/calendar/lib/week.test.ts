import { afterEach, describe, expect, test } from "bun:test";
import { calendarEventSchema } from "../schemas";
import { timedEvent, wholeDayEvent } from "../__tests__/sample-events";
import { daysOfEvent, daysOfWeek, placeEvents, weekPeriod } from "./week";

/** A viewer in UTC. */
const clock = {
  dayKey: (value: string | Date) => new Date(value).toISOString().slice(0, 10),
  hoursOfDay: (value: string | Date) =>
    new Date(value).getUTCHours() + new Date(value).getUTCMinutes() / 60,
};
const on = (day: string) => ({ first: day, last: day });
const timed = (id: string, from: string, to: string) =>
  calendarEventSchema.parse(timedEvent(id, id, `2026-12-${from}:00Z`, `2026-12-${to}:00Z`));

describe("the calendar's week", () => {
  test("shows the weekend only when something is planned in it", () => {
    expect(daysOfWeek("2026-12-21", [on("2026-12-22")])).toHaveLength(5);
    expect(daysOfWeek("2026-12-21", [on("2026-12-26")])).toHaveLength(6);
    expect(daysOfWeek("2026-12-21", [{ first: "2026-12-01", last: "2027-01-31" }])).toHaveLength(7);
  });
});

describe("the period the calendar asks for", () => {
  // The runtime reads the zone of every local date from TZ, as a browser takes it from its system.
  const env = process.env;
  const zone = env.TZ;
  afterEach(() => {
    if (zone === undefined) delete env.TZ;
    else env.TZ = zone;
  });

  test("runs from Monday to the next Monday in the browser's zone, as instants with Z", () => {
    env.TZ = "Europe/Istanbul";
    expect(weekPeriod("2026-12-21")).toEqual({
      from: "2026-12-20T21:00:00.000Z",
      to: "2026-12-27T21:00:00.000Z",
      timeZone: "Europe/Istanbul",
    });
  });

  test("a week with a change to summer time is an hour shorter", () => {
    env.TZ = "Europe/Berlin";
    expect(weekPeriod("2027-03-22")).toEqual({
      from: "2027-03-21T23:00:00.000Z",
      to: "2027-03-28T22:00:00.000Z",
      timeZone: "Europe/Berlin",
    });
  });
});

describe("the days of an event", () => {
  test("a whole day is the day the server names, whatever the viewer's zone", () => {
    const event = calendarEventSchema.parse(wholeDayEvent("a", "a", "2026-12-24", "2026-12-25"));
    const elsewhere = { dayKey: () => "1999-01-01", hoursOfDay: () => 5 };
    expect(daysOfEvent(event, elsewhere)).toEqual({ first: "2026-12-24", last: "2026-12-25" });
  });

  test("an event until midnight is not on the next day", () => {
    expect(daysOfEvent(timed("a", "22T20:00", "23T00:00"), clock)).toEqual(on("2026-12-22"));
    expect(daysOfEvent(timed("a", "22T20:00", "23T01:00"), clock).last).toBe("2026-12-23");
  });
});

describe("the events of a day", () => {
  const place = (day: string, ...events: ReturnType<typeof timed>[]) =>
    placeEvents(events, day, clock).map(({ event, lane, laneCount }) => [
      event.id,
      `${lane + 1}/${laneCount}`,
    ]);

  test("stand beside each other when they overlap, and alone when they only touch", () => {
    expect(
      place(
        "2026-12-22",
        timed("a", "22T09:00", "22T11:00"),
        timed("b", "22T10:00", "22T12:00"),
        timed("c", "22T11:00", "22T13:00"),
        timed("d", "22T13:00", "22T14:00")
      )
    ).toEqual([
      ["a", "1/2"],
      ["b", "2/2"],
      ["c", "1/2"],
      ["d", "1/1"],
    ]);
  });

  test("a short event takes the room its title needs", () => {
    expect(
      place("2026-12-22", timed("a", "22T09:00", "22T09:05"), timed("b", "22T09:15", "22T10:00"))
    ).toEqual([
      ["a", "1/2"],
      ["b", "2/2"],
    ]);
  });

  test("one that runs past midnight is on both days", () => {
    const night = timed("night", "22T22:00", "23T02:00");
    const hours = (day: string) =>
      placeEvents([night], day, clock).map(({ start, end }) => [start, end]);
    expect(hours("2026-12-22")).toEqual([[22, 24]]);
    expect(hours("2026-12-23")).toEqual([[0, 2]]);
    expect(hours("2026-12-24")).toEqual([]);
  });
});
