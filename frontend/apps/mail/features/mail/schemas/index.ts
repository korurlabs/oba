import { z } from "zod";
import { instantSchema } from "@oba/shared/lib/date-schemas";
import { eventTimeSchema } from "@/lib/event-time";

/** The folders of every mailbox, in the order of the menu. */
export const MailFolderSchema = z.enum([
  "inbox",
  "later",
  "drafts",
  "sent",
  "archive",
  "blocked",
  "trash",
]);
export type MailFolder = z.infer<typeof MailFolderSchema>;
export const MailFolder = MailFolderSchema.enum;

/** The mailboxes a team shares, beside the user's own. */
export const SharedMailboxSchema = z.enum(["info", "sales"]);
export type SharedMailbox = z.infer<typeof SharedMailboxSchema>;
export const SharedMailbox = SharedMailboxSchema.enum;

/** What a mail list page can show: one of the user's folders, or the inbox of a shared mailbox. */
export const MailViewSchema = z.enum([...MailFolderSchema.options, ...SharedMailboxSchema.options]);
export type MailView = z.infer<typeof MailViewSchema>;

/** The person or system on the other side of a mail: its sender, or the recipient of a sent mail. */
export const mailContactSchema = z
  .object({
    name: z.string(),
    /** The customer or supplier the person belongs to; null for a colleague or an unknown sender. */
    organization: z.string().nullable().default(null),
    address: z.string(),
  })
  // A sender without a name is known by the address.
  .transform((contact) => ({ ...contact, name: contact.name || contact.address }));
export type MailContact = z.infer<typeof mailContactSchema>;

/** How the user answered a mail; it stays in the inbox and no longer asks for an answer. */
export const MailAnswerSchema = z.enum(["replied", "accepted", "declined"]);
export type MailAnswer = z.infer<typeof MailAnswerSchema>;
export const MailAnswer = MailAnswerSchema.enum;

/** One row of a mail list. */
export const mailSummarySchema = z.object({
  id: z.string(),
  folder: MailFolderSchema,
  /** The shared mailbox the mail arrived in; null for the user's own. */
  mailbox: SharedMailboxSchema.nullable(),
  contact: mailContactSchema,
  /** Whether the user's side sent it, so the contact is its recipient. */
  isOutgoing: z.boolean(),
  date: instantSchema,
  subject: z.string(),
  /** What the mail is about, in one line. */
  preview: z.string(),
  isUnread: z.boolean(),
  /** Left out by a server that cannot tell. */
  needsAnswer: z.boolean().default(false),
  answer: MailAnswerSchema.nullable(),
  /** Whether the mail is in Blocked, or lay there before it was put in the bin. */
  isBlocked: z.boolean().nullish(),
});
export type MailSummary = z.infer<typeof mailSummarySchema>;

/** A part of a mail list, newest first. */
export const mailPageSchema = z.object({
  items: mailSummarySchema.array(),
  /** Whether more mail follows the last one. */
  hasOlder: z.boolean(),
});
export type MailPage = z.infer<typeof mailPageSchema>;

/** The Oba app a record named in a summary is kept in. */
export const LinkedAppSchema = z.enum(["otak", "kazan", "drive"]);

/** The lengths and language the prepared reply comes in. */
export const ReplyVersionSchema = z.enum(["normal", "shorter", "turkish"]);
export type ReplyVersion = z.infer<typeof ReplyVersionSchema>;
export const ReplyVersion = ReplyVersionSchema.enum;

/**
 * An address or file name beside the one it imitates, cut in three so the
 * part that differs can be marked.
 */
export const lookalikeSchema = z.object({
  label: z.string(),
  start: z.string(),
  different: z.string(),
  end: z.string(),
});
export type Lookalike = z.infer<typeof lookalikeSchema>;

/** The address a mail is sent from: the user's own, or a shared mailbox. */
export const MailSenderSchema = z.enum(["own", ...SharedMailboxSchema.options]);

/** A file of a mail, by the id it is sent along with. */
export const mailFileSchema = z.object({
  id: z.string(),
  name: z.string(),
  contentType: z.string(),
});
export type MailFile = z.infer<typeof mailFileSchema>;

export const attachmentSchema = mailFileSchema.extend({ size: z.number() });
export type Attachment = z.infer<typeof attachmentSchema>;

/** A whole mail. The parts that are null do not apply to it, or the server cannot fill them. */
export const mailSchema = mailSummarySchema.extend({
  /** Plain text; an empty line parts two paragraphs. */
  text: z.string(),
  /** The mail as its sender laid it out, or null when it is plain text. Written by strangers. */
  html: z.string().nullable(),
  /** Whether pictures on other servers were left out of `html`. */
  hasBlockedImages: z.boolean(),
  /** Whether only the first part of a very long mail is in `text`. */
  isCut: z.boolean(),
  /** The user's address it was sent from or arrived at. */
  from: MailSenderSchema,
  /** Sent by a system, so nobody reads an answer to it. */
  isAutomatic: z.boolean(),
  summary: z
    .object({
      text: z.string(),
      links: z.array(z.object({ label: z.string(), app: LinkedAppSchema })),
    })
    .nullable()
    .default(null),
  attachments: attachmentSchema.array(),
  /** The reply AI prepared. */
  preparedReply: z
    .object({ texts: z.record(ReplyVersionSchema, z.string()) })
    .nullable()
    .default(null),
  /** `isFree` is null when the user's own calendar could not be read. */
  invitation: eventTimeSchema
    .and(z.object({ isFree: z.boolean().nullable() }))
    .nullable()
    .default(null),
  /** Who the mail went to; null from a server that does not tell, and then `contact` stands for them. */
  to: mailContactSchema.array().nullish(),
  cc: mailContactSchema.array().nullish(),
  /** Who gets a plain reply; null for a mail in Blocked, and from a server that does not tell. */
  replyTo: z
    .union([mailContactSchema.array(), mailContactSchema.transform((contact) => [contact])])
    .nullish(),
  /** Who gets a reply to all, as the server works it out; null when that is not possible. */
  replyAll: z
    .object({ to: mailContactSchema.array(), cc: mailContactSchema.array().default([]) })
    .nullish(),
  /** Why a dangerous mail was kept out of the inbox. */
  block: z
    .object({
      title: z.string(),
      text: z.string(),
      trusted: lookalikeSchema,
      received: lookalikeSchema,
      reasons: z.array(z.string()),
    })
    .nullable()
    .default(null),
});
export type Mail = z.infer<typeof mailSchema>;

/**
 * Whether a mail was found dangerous, so it is only shown with its warning and
 * without its files and layout. Deleting it does not make it safe: in the bin
 * every mail counts as dangerous unless the server says that it was not.
 */
export const isDangerous = ({ folder, isBlocked }: MailSummary): boolean =>
  folder === MailFolder.blocked || (folder === MailFolder.trash && isBlocked !== false);

/** What stands in a mail being written; a draft may be incomplete. */
export const composeValuesSchema = z.object({
  from: MailSenderSchema,
  to: z.string().array(),
  cc: z.string().array(),
  subject: z.string(),
  text: z.string(),
  attachments: attachmentSchema.array(),
});
export type ComposeValues = z.infer<typeof composeValuesSchema>;

/** Whether an address is one the API sends to. */
export const isFullAddress = (address: string): boolean =>
  z.string().email().safeParse(address).success;

/** The most addresses the API takes in To and Cc together. */
export const MAX_RECIPIENTS = 50;

type ComposeErrorKey = "toRequired" | "toInvalid" | "tooManyRecipients";

/** The same mail when it is sent, which needs one recipient and full addresses. */
export const composeFormSchema = (
  t: (key: ComposeErrorKey, values?: { count: number }) => string
) =>
  composeValuesSchema.superRefine(({ to, cc }, context) => {
    const issue = (path: "to" | "cc", message: string) =>
      context.addIssue({ code: "custom", path: [path], message });
    if (to.length === 0) issue("to", t("toRequired"));
    if (!to.every(isFullAddress)) issue("to", t("toInvalid"));
    if (!cc.every(isFullAddress)) issue("cc", t("toInvalid"));
    if (to.length + cc.length > MAX_RECIPIENTS)
      issue("to", t("tooManyRecipients", { count: MAX_RECIPIENTS }));
  });

/** The longest values the API takes. */
export const LONGEST = { to: 320, subject: 900, text: 200_000 } as const;

/** The files the API takes with one mail, and their size together; one file may use all of it. */
export const MAX_FILES = 20;
export const MAX_MAIL_BYTES = 25 * 1024 * 1024;

/** What the API names with a request it refused for its size. */
export const sizeRefusalSchema = z.object({ limitBytes: z.number().int().positive() });
export type SizeRefusal = z.infer<typeof sizeRefusalSchema>;

/** A written mail, to send or to keep as a draft. */
export const writtenMailSchema = composeValuesSchema.extend({
  /** The draft it continues; null when it was never saved. */
  draftId: z.string().nullable(),
});
export type WrittenMail = z.infer<typeof writtenMailSchema>;

/**
 * Names one mail or reply for as long as the user tries to send it, so the
 * server sends it once however often it is asked to.
 */
const withSendId = { sendId: z.string() };
export const sentMailSchema = writtenMailSchema.extend(withSendId);
export type SentMail = z.infer<typeof sentMailSchema>;
export const sentReplySchema = writtenMailSchema.pick({ text: true, attachments: true }).extend({
  mailId: z.string(),
  /** Whether the reply goes to everybody in `replyAll`, which the server works out again. */
  replyAll: z.boolean(),
  ...withSendId,
});
export type SentReply = z.infer<typeof sentReplySchema>;

/** The answer to a change of mail: the token that undoes it, or null when it can no longer be undone. */
export const mailChangeSchema = z.object({
  undoToken: z.string().nullable().default(null),
  /** The addresses of a send that did not get the mail, when the others already had it. */
  refusedRecipients: z.string().array().optional(),
});
export type MailChange = z.infer<typeof mailChangeSchema>;

export const savedDraftSchema = mailChangeSchema.extend({
  /** A new id after every save: a mail on the server never changes. */
  draftId: z.string(),
});

/**
 * What became of a send. Unless it is "sent", nobody got the mail. "limitReached":
 * the mailbox sent to more people in the last hour than it may, and names no address.
 */
export const SendOutcomeSchema = z.enum([
  "sent",
  "recipientOutside",
  "recipientRefused",
  "limitReached",
]);
export type SendOutcome = z.infer<typeof SendOutcomeSchema>;
export const SendOutcome = SendOutcomeSchema.enum;

export const sentAnswerSchema = mailChangeSchema.extend({
  outcome: SendOutcomeSchema,
  /** The addresses that did not get the mail. When it was sent, the others did. */
  refusedRecipients: z.string().array().default([]),
});
export type SentAnswer = z.infer<typeof sentAnswerSchema>;

/** What a mail list is asked for. */
export const mailListRequestSchema = z.object({
  view: MailViewSchema,
  search: z.string().optional(),
  /** Whether mail that was read is left out. */
  unreadOnly: z.boolean().optional(),
  /** The mail after which the page starts; the newest mail when left out. */
  before: z.string().optional(),
  limit: z.number().int().positive().optional(),
});
export type MailListRequest = z.infer<typeof mailListRequestSchema>;

/** The numbers beside the menu's folders: unread mail in the inbox, all mail in the others. */
export const mailCountsSchema = z.object({
  inbox: z.number().int(),
  later: z.number().int(),
  drafts: z.number().int(),
  blocked: z.number().int(),
});
export type MailCounts = z.infer<typeof mailCountsSchema>;
