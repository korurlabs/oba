import type { ApiResponse } from "@oba/shared/schema";
import { ApiError } from "@oba/shared/api/axios";
import { findMail, findMails } from "../sample/mail-store";
import {
  MailFolder,
  mailSummarySchema,
  type Mail,
  type MailCounts,
  type MailListRequest,
  type MailSummary,
} from "../schemas";

/*
 * Mail has no server yet: these functions answer from the sample mail in the
 * envelope of the Oba API. They are the only code that knows, so connecting a
 * server changes this file and no hook or component.
 */

/** The code of a mail that does not exist or is not the user's. */
export const MAIL_NOT_FOUND = "MAIL_NOT_001";

function answer<T>(data: T): ApiResponse<T> {
  return { success: true, message: "", data };
}

/** The sample mail with this id, or the refusal a server would give. */
function requireMail(mailId: string): Mail {
  const mail = findMail(mailId);
  if (!mail) throw new ApiError("Mail not found", { status: 404, code: MAIL_NOT_FOUND });
  return mail;
}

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
