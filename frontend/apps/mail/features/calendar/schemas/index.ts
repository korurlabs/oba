import { z } from "zod";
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
