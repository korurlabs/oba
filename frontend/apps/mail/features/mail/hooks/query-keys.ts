import type { SharedMailbox } from "../schemas";
import type { MailListFilter } from "../lib/mail-queries";

/**
 * Query keys of the mail. Every key starts with the owner, a user in an
 * organization, so nobody sees the mail of another person or organization.
 */
export const MAIL_KEYS = {
  all: (owner: string) => ["mails", owner] as const,
  lists: (owner: string) => [...MAIL_KEYS.all(owner), "list"] as const,
  list: (owner: string, filter: MailListFilter) => [...MAIL_KEYS.lists(owner), filter] as const,
  counts: (owner: string) => [...MAIL_KEYS.all(owner), "counts"] as const,
  detail: (owner: string, mailId: string) => [...MAIL_KEYS.all(owner), "detail", mailId] as const,
  /** Apart from the mail, because no change of a mail changes who is in a mailbox. */
  membership: (owner: string, mailbox: SharedMailbox) =>
    ["mailbox-membership", owner, mailbox] as const,
  /** Files saved in Drive from this page; the mail itself does not know it. */
  savedFile: (owner: string, mailId: string, fileId: string) =>
    ["mail-saved-files", owner, mailId, fileId] as const,
  /** Apart from the mail, so no change of mail reads the file again: a received mail never changes. */
  calendarState: (owner: string, mailId: string, fileId: string) =>
    ["mail-calendar-state", owner, mailId, fileId] as const,
};
