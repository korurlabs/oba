import { z } from "zod";
import { dateOnlySchema, instantSchema } from "@oba/shared/lib/date-schemas";

/**
 * When an event or an invitation takes place: between two instants, or on
 * whole days. A whole day is a calendar day that is the same for everybody, so
 * it is never read as an instant, which would shift it in another time zone.
 */
export const eventTimeSchema = z.discriminatedUnion("isAllDay", [
  z.object({ isAllDay: z.literal(false), startsAt: instantSchema, endsAt: instantSchema }),
  /** `endDate` is the last day itself. */
  z.object({ isAllDay: z.literal(true), startDate: dateOnlySchema, endDate: dateOnlySchema }),
]);
export type EventTime = z.infer<typeof eventTimeSchema>;
