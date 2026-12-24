import { z } from "zod";
import { instantSchema } from "@oba/shared/lib/date-schemas";
import { MailAnswerSchema } from "@/features/mail/schemas";

/** Where an event takes place; a private one is time the user keeps free. */
export const EventPlaceSchema = z.enum(["chat", "office", "private"]);
export const EventPlace = EventPlaceSchema.enum;

export const calendarEventSchema = z.object({
  id: z.string(),
  title: z.string(),
  startsAt: instantSchema,
  endsAt: instantSchema,
  place: EventPlaceSchema,
  people: z.array(z.string()),
  notes: z.string(),
  /** The mail that invited the user and how they answered it; null for an event of their own. */
  invitation: z.object({ mailId: z.string(), answer: MailAnswerSchema.nullable() }).nullable(),
});
export type CalendarEvent = z.infer<typeof calendarEventSchema>;
