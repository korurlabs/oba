import { z } from "zod";
import { instantSchema } from "@oba/shared/lib/date-schemas";
import { MailAnswerSchema } from "@/features/mail/schemas";
import { eventTimeSchema } from "@/lib/event-time";

/** Where an event takes place; a private one is time the user keeps free. */
export const EventPlaceSchema = z.enum(["chat", "office", "private"]);
export const EventPlace = EventPlaceSchema.enum;

export const calendarEventSchema = eventTimeSchema.and(
  z.object({
    id: z.string(),
    /** Empty when the organizer gave none. */
    title: z.string(),
    place: EventPlaceSchema,
    /** Everybody invited, without the user. */
    people: z.array(z.string()),
    notes: z.string(),
    /** How the user answered the invitation; null for an event of their own. */
    invitation: z
      .object({
        /** An invitation is accepted or declined, never replied to. */
        answer: MailAnswerSchema.exclude(["replied"]).nullable(),
        /** The mail that can be answered; null when the server does not know it. */
        mailId: z.string().nullable().default(null),
      })
      .nullable(),
  })
);
export type CalendarEvent = z.infer<typeof calendarEventSchema>;

/**
 * What `GET /mail/calendar/events` asks for: the moments a range of the
 * viewer's days runs between (`to` is no part of it) and the IANA zone those
 * days are counted in, which tells the server on which days an event of whole
 * days falls.
 */
export const calendarEventsRequestSchema = z.object({
  from: instantSchema,
  to: instantSchema,
  timeZone: z.string(),
});
export type CalendarEventsRequest = z.infer<typeof calendarEventsRequestSchema>;
