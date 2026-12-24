import { z } from "zod";

/** The folders of every mailbox, in the order of the menu. */
export const MailFolderSchema = z.enum(["inbox", "later", "drafts", "sent", "archive", "blocked"]);
export type MailFolder = z.infer<typeof MailFolderSchema>;
export const MailFolder = MailFolderSchema.enum;

/** The mailboxes a team shares, beside the user's own. */
export const SharedMailboxSchema = z.enum(["info", "sales"]);
export type SharedMailbox = z.infer<typeof SharedMailboxSchema>;
export const SharedMailbox = SharedMailboxSchema.enum;

/** What a mail list page can show: one of the user's folders, or the inbox of a shared mailbox. */
export const MailViewSchema = z.enum([...MailFolderSchema.options, ...SharedMailboxSchema.options]);
export type MailView = z.infer<typeof MailViewSchema>;
