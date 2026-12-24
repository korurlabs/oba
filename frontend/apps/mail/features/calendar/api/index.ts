import type { ApiResponse } from "@oba/shared/schema";
import { getMail } from "@/features/mail/api";
import { MailAnswer } from "@/features/mail/schemas";
import { addDaysToDateOnly } from "@oba/shared/lib/date-only";
import { SAMPLE_EVENTS } from "../sample/sample-events";
import type { CalendarEvent } from "../schemas";

/*
 * Like mail, the calendar has no server yet and answers from sample events.
 * This file is the only code that knows.
 */

/**
 * The events of a week, given by its Monday, in order of time. The range has a
 * day to spare on both sides, because the viewer's week starts and ends at
 * another moment than the week in UTC. A declined invitation is left out.
 */
export async function listEvents(week: string): Promise<ApiResponse<CalendarEvent[]>> {
  const from = Date.parse(addDaysToDateOnly(week, -1));
  const to = Date.parse(addDaysToDateOnly(week, 8));
  const inRange = SAMPLE_EVENTS.filter(
    ({ startsAt, endsAt }) => Date.parse(endsAt) > from && Date.parse(startsAt) < to
  );
  const events = await Promise.all(
    inRange.map(async ({ invitationMailId, ...event }): Promise<CalendarEvent> => {
      if (!invitationMailId) return { ...event, invitation: null };
      const answer = (await getMail(invitationMailId)).data?.answer ?? null;
      return { ...event, invitation: { mailId: invitationMailId, answer } };
    })
  );
  const data = events
    .filter((event) => event.invitation?.answer !== MailAnswer.declined)
    .sort((a, b) => Date.parse(a.startsAt) - Date.parse(b.startsAt));
  return { success: true, message: "", data };
}
