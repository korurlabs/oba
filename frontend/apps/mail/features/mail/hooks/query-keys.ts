import type { SharedMailbox } from "../schemas";
import type { MailListFilter } from "../lib/mail-queries";

/**
 * Query keys of the mail. Every key starts with the organization, so the
 * mailboxes of one organization never show under another.
 */
export const MAIL_KEYS = {
  all: (organizationId: string) => ["mails", organizationId] as const,
  lists: (organizationId: string) => [...MAIL_KEYS.all(organizationId), "list"] as const,
  list: (organizationId: string, filter: MailListFilter) =>
    [...MAIL_KEYS.lists(organizationId), filter] as const,
  counts: (organizationId: string) => [...MAIL_KEYS.all(organizationId), "counts"] as const,
  detail: (organizationId: string, mailId: string) =>
    [...MAIL_KEYS.all(organizationId), "detail", mailId] as const,
  /** Apart from the mail, because no change of a mail changes who is in a mailbox. */
  membership: (organizationId: string, mailbox: SharedMailbox) =>
    ["mailbox-membership", organizationId, mailbox] as const,
  /** Files saved in Drive from this page; the mail itself does not know it. */
  savedFile: (organizationId: string, mailId: string, fileId: string) =>
    ["mail-saved-files", organizationId, mailId, fileId] as const,
};
