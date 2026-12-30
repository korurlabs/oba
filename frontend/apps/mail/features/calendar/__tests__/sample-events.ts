import { findMail } from "@/features/mail/__tests__/mail-store";
import { EventPlace } from "../schemas";

type SampleEvent = {
  id: string;
  title: string;
  startsAt: string;
  endsAt: string;
  place: string;
  people: string[];
  notes: string;
  /** The sample mail that invited the user. */
  invitationMailId?: string;
};

/** The people are invented. */
const SAMPLE_EVENTS: readonly SampleEvent[] = [
  {
    id: "week-planning",
    title: "Week planning",
    startsAt: "2026-12-21T09:00:00+03:00",
    endsAt: "2026-12-21T10:00:00+03:00",
    place: EventPlace.chat,
    people: ["Ayla Demir", "Elif Şahin", "Kerem Aydın", "Deniz Yılmaz"],
    notes: "Open tickets, and who covers the holidays.",
  },
  {
    id: "ege-renewal",
    title: "Ege Medikal renewal",
    startsAt: "2026-12-21T14:00:00+03:00",
    endsAt: "2026-12-21T15:00:00+03:00",
    place: EventPlace.chat,
    people: ["Ayla Demir", "Mert Yıldız"],
    notes: "Mert sent the call notes by mail.",
  },
  {
    id: "release-notes",
    title: "Release notes",
    startsAt: "2026-12-22T13:00:00+03:00",
    endsAt: "2026-12-22T15:00:00+03:00",
    place: EventPlace.private,
    people: ["Ayla Demir"],
    notes: "Read the two changed lines.",
  },
  {
    id: "atlas-go-live",
    title: "Atlas go-live check",
    startsAt: "2026-12-23T14:00:00+03:00",
    endsAt: "2026-12-23T15:00:00+03:00",
    place: EventPlace.chat,
    people: ["Ayla Demir", "Kerem Aydın", "Selin Aksoy"],
    notes: "Bring the network check and the signed SLA appendix.",
  },
  {
    id: "access-review",
    title: "Access review",
    startsAt: "2026-12-24T10:00:00+03:00",
    endsAt: "2026-12-24T11:00:00+03:00",
    place: EventPlace.chat,
    people: ["Deniz Yılmaz", "Ayla Demir", "Kerem Aydın"],
    notes: "Admin roles, and devices that failed a check.",
    invitationMailId: "access-review",
  },
  {
    id: "yearly-budget",
    title: "Yearly budget",
    startsAt: "2026-12-24T13:00:00+03:00",
    endsAt: "2026-12-24T15:00:00+03:00",
    place: EventPlace.private,
    people: ["Ayla Demir"],
    notes: "No meetings in this block.",
  },
  {
    id: "year-close",
    title: "Year close",
    startsAt: "2026-12-25T15:00:00+03:00",
    endsAt: "2026-12-25T16:30:00+03:00",
    place: EventPlace.office,
    people: ["Ayla Demir", "Elif Şahin", "Kerem Aydın", "Deniz Yılmaz", "Mert Yıldız"],
    notes: "With the whole team.",
  },
];

const WHOLE_DAYS = { isAllDay: true, startsAt: null, endsAt: null };

/** Events a test adds to the sample, in the shape the API sends. */
export const extraEvents: Record<string, unknown>[] = [];

/** An event on whole days, as the API sends it. */
export function wholeDayEvent(id: string, title: string, startDate: string, endDate: string) {
  const rest = { place: "office", people: [], notes: "", invitation: null };
  return { id, title, ...WHOLE_DAYS, startDate, endDate, ...rest };
}

/** An event between two moments, as the API sends it. */
export function timedEvent(id: string, title: string, startsAt: string, endsAt: string) {
  const time = { isAllDay: false, startsAt, endsAt, startDate: null, endDate: null };
  return { id, title, ...time, place: "office", people: [], notes: "", invitation: null };
}

/** An instant with `Z` or an offset, as the API reads `from` and `to`; null for anything else. */
function instantOf(value: string | undefined): number | null {
  return value && /(Z|[+-]\d\d:\d\d)$/.test(value) ? Date.parse(value) : null;
}

/**
 * What the API answers for a period: the events that overlap it, and no declined
 * one. Null, which the API refuses, when `from`, `to` or `timeZone` is missing.
 */
export function answerEvents(params: Record<string, string>) {
  const [from, to] = [instantOf(params.from), instantOf(params.to)];
  if (from === null || to === null || !params.timeZone) return null;
  const events = SAMPLE_EVENTS.filter(
    ({ startsAt, endsAt }) => Date.parse(endsAt) > from && Date.parse(startsAt) < to
  ).map(({ invitationMailId, ...event }) => ({
    ...event,
    ...{ isAllDay: false, startDate: null, endDate: null },
    invitation: invitationMailId
      ? { mailId: invitationMailId, answer: findMail(invitationMailId)?.answer ?? null }
      : null,
  }));
  return [...events, ...extraEvents].filter((event) => {
    const invitation = event.invitation as { answer: string | null } | null;
    return invitation?.answer !== "declined";
  });
}
