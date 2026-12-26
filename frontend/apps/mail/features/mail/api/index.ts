import type { ApiResponse } from "@oba/shared/schema";
import { ApiError } from "@oba/shared/api/axios";
import {
  changeMails,
  findContact,
  findMail,
  findMails,
  newMailId,
  undoChange,
} from "../sample/mail-store";
import { MAIL_NOT_FOUND } from "../lib/mail-problem";
import { SAMPLE_PROPOSAL } from "../sample/sample-mails";
import {
  MailAnswer,
  MailFolder,
  SharedMailboxSchema,
  mailSummarySchema,
  type DraftProposal,
  type Mail,
  type MailChange,
  type MailCounts,
  type MailListRequest,
  type MailSummary,
  type WrittenMail,
} from "../schemas";

/*
 * Mail has no server yet: these functions answer from the sample mail in the
 * envelope of the Oba API. They are the only code that knows, so connecting a
 * server changes this file and no hook or component.
 */

/** The code of an undo that comes too late or twice. */
export const CHANGE_NOT_FOUND = "MAIL_NOT_002";

function answer<T>(data: T): ApiResponse<T> {
  return { success: true, message: "", data };
}

/** The sample mail with this id, or the refusal a server would give. */
function requireMail(mailId: string): Mail {
  const mail = findMail(mailId);
  if (!mail) throw new ApiError("Mail not found", { status: 404, code: MAIL_NOT_FOUND });
  return mail;
}

/** Whether an invitation can be answered here: the answer reaches only the sample mail. */
export const canAnswerInvitation = (mailId: string) => findMail(mailId) !== undefined;

/** The mail of a folder or shared mailbox, newest first, narrowed by a search in names and text. */
export async function listMails({
  view,
  search = "",
}: MailListRequest): Promise<ApiResponse<MailSummary[]>> {
  return answer(findMails(view, search).map((mail) => mailSummarySchema.parse(mail)));
}

/** One whole mail. */
export async function getMail(mailId: string): Promise<ApiResponse<Mail>> {
  return answer(requireMail(mailId));
}

/** The numbers beside the menu's folders. */
export async function getMailCounts(): Promise<ApiResponse<MailCounts>> {
  return answer({
    inbox: findMails(MailFolder.inbox, "").filter((mail) => mail.isUnread).length,
    later: findMails(MailFolder.later, "").length,
    drafts: findMails(MailFolder.drafts, "").length,
    blocked: findMails(MailFolder.blocked, "").length,
  });
}

/** Changes one mail and answers with the token that undoes it. */
function changeMail(
  mailId: string,
  change: (mail: Mail) => Partial<Mail>
): ApiResponse<MailChange> {
  const mail = requireMail(mailId);
  return answer({ undoToken: changeMails([{ ...mail, ...change(mail) }]) });
}

/** Moves a mail to another folder. */
export async function moveMail(request: { mailId: string; folder: MailFolder }) {
  return changeMail(request.mailId, () => ({ folder: request.folder }));
}

/** Deletes a mail; only the undo of this change can bring it back. */
export async function deleteMail(mailId: string): Promise<ApiResponse<MailChange>> {
  requireMail(mailId);
  return answer({ undoToken: changeMails([], [mailId]) });
}

export async function markMailRead(mailId: string) {
  return changeMail(mailId, () => ({ isUnread: false }));
}

/** Creates a Kazan ticket from a mail and links it in the summary. */
export async function createTicket(mailId: string) {
  return changeMail(mailId, ({ summary }) => ({
    hasTicket: true,
    summary: summary && {
      ...summary,
      links: [...summary.links, { label: "New ticket in Operate", app: "kazan" }],
    },
  }));
}

/** Saves the attachment of a mail in the Drive library. */
export async function saveAttachment(mailId: string) {
  return changeMail(mailId, ({ attachment }) => ({
    attachment: attachment && { ...attachment, isSavedToDrive: true },
  }));
}

/** Undoes one earlier change by its token. */
export async function undoMailChange(undoToken: string): Promise<ApiResponse<null>> {
  if (!undoChange(undoToken)) {
    throw new ApiError("Nothing to undo", { status: 404, code: CHANGE_NOT_FOUND });
  }
  return answer(null);
}

/** One line for the list: the first line that says something, so a greeting ("Hi Ayla,") is skipped. */
function previewOf(text: string): string {
  const [first = "", second] = text.split("\n").filter((line) => line.trim() !== "");
  const isGreeting = first.trimEnd().endsWith(",");
  return (isGreeting && second !== undefined ? second : first).slice(0, 80);
}

/** Sends a reply: it appears in Sent, and the mail no longer asks for an answer. */
export async function replyToMail({
  mailId,
  text,
  hasAttachment,
}: {
  mailId: string;
  text: string;
  /** Whether the prepared attachment goes with it. */
  hasAttachment: boolean;
}): Promise<ApiResponse<MailChange>> {
  const mail = requireMail(mailId);
  const reply: Mail = {
    ...mail,
    id: newMailId(),
    folder: MailFolder.sent,
    mailbox: null,
    isOutgoing: true,
    isUnread: false,
    needsAnswer: false,
    date: new Date().toISOString(),
    subject: mail.subject.startsWith("Re: ") ? mail.subject : `Re: ${mail.subject}`,
    preview: previewOf(text),
    text,
    summary: null,
    attachment:
      hasAttachment && mail.preparedReply?.attachment
        ? { name: mail.preparedReply.attachment, isSavedToDrive: true }
        : null,
    preparedReply: null,
  };
  const answered: Mail = { ...mail, answer: MailAnswer.replied, needsAnswer: false };
  return answer({ undoToken: changeMails([answered, reply]) });
}

/** Accepts or declines the invitation in a mail. */
export async function answerInvitation(request: {
  mailId: string;
  answer: Exclude<MailAnswer, "replied">;
}) {
  return changeMail(request.mailId, () => ({ answer: request.answer, needsAnswer: false }));
}

/** A written mail as a draft, in place of the one it continues. */
function toDraft({ draftId, from, to, subject, text, attachment }: WrittenMail): Mail {
  return {
    id: draftId ?? newMailId(),
    folder: MailFolder.drafts,
    mailbox: SharedMailboxSchema.safeParse(from).data ?? null,
    contact: findContact(to) ?? { name: to, organization: null, address: to },
    isOutgoing: true,
    date: new Date().toISOString(),
    subject,
    preview: previewOf(text),
    isUnread: false,
    needsAnswer: false,
    answer: null,
    text,
    isAutomatic: false,
    summary: null,
    attachment: attachment === null ? null : { name: attachment, isSavedToDrive: false },
    preparedReply: null,
    invitation: null,
    block: null,
    hasTicket: false,
  };
}

export async function saveDraft(written: WrittenMail): Promise<ApiResponse<MailChange>> {
  return answer({ undoToken: changeMails([toDraft(written)]) });
}

/** Sends a written mail. It is a draft first, so the undo gives the text back. */
export async function sendMail(written: WrittenMail): Promise<ApiResponse<MailChange>> {
  const draft = toDraft(written);
  changeMails([draft]);
  return answer({ undoToken: changeMails([{ ...draft, folder: MailFolder.sent }]) });
}

/** Writes a mail from a few words. The sample knows one mail, whatever the words are. */
export async function writeDraft(_brief: string): Promise<ApiResponse<DraftProposal>> {
  return answer(SAMPLE_PROPOSAL);
}
