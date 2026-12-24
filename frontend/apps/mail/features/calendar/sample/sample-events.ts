import { EventPlace, type CalendarEvent } from "../schemas";

type SampleEvent = Omit<CalendarEvent, "invitation"> & {
  /** The sample mail that invited the user. */
  invitationMailId?: string;
};

/** The events the calendar shows until it is connected to a server; the people are invented. */
export const SAMPLE_EVENTS: readonly SampleEvent[] = [
  {
    id: "week-planning",
    title: "Week planning",
    startsAt: "2026-12-21T09:00:00+03:00",
    endsAt: "2026-12-21T10:00:00+03:00",
    place: EventPlace.chat,
    people: ["Ayla Demir", "Elif Şahin", "Kerem Aydın", "Deniz Kaya"],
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
    people: ["Deniz Kaya", "Ayla Demir", "Kerem Aydın"],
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
    people: ["Ayla Demir", "Elif Şahin", "Kerem Aydın", "Deniz Kaya", "Mert Yıldız"],
    notes: "With the whole team.",
  },
];
