import type { MailListRequest } from "../schemas";

/**
 * Query keys of the mail. Every key starts with the organization, so the
 * mailboxes of one organization never show under another. Kept out of the
 * "use client" hook file so a server page can prefetch under the exact keys
 * the hooks read.
 */
export const MAIL_KEYS = {
  all: (organizationId: string) => ["mails", organizationId] as const,
  lists: (organizationId: string) => [...MAIL_KEYS.all(organizationId), "list"] as const,
  list: (organizationId: string, request: MailListRequest) =>
    [...MAIL_KEYS.lists(organizationId), request] as const,
  counts: (organizationId: string) => [...MAIL_KEYS.all(organizationId), "counts"] as const,
  detail: (organizationId: string, mailId: string) =>
    [...MAIL_KEYS.all(organizationId), "detail", mailId] as const,
};
