import { MAIL_KEYS } from "@/features/mail/hooks/query-keys";

/**
 * Query keys of the calendar. They stand under the mail's own key, because
 * answering an invitation in a mail changes the event and the other way round.
 */
export const CALENDAR_KEYS = {
  week: (owner: string, week: string) => [...MAIL_KEYS.all(owner), "events", week] as const,
};
