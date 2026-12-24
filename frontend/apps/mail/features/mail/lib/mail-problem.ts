import { isApiError } from "@oba/shared/api/axios";

/** Why mail could not be shown, as far as the user can do something different about it. */
export type MailProblem =
  "sessionEnded" | "noAccess" | "noMailbox" | "mailGone" | "offline" | "unreachable" | "failed";

/** The user has no mailbox, or is not in the shared one that was asked for. */
export const MAILBOX_NOT_FOUND = "STW_NOT_001";

/** The mail does not exist (any more) or is not the user's. */
export const MAIL_NOT_FOUND = "MAIL_NOT_001";

const PROBLEM_OF_CODE: Partial<Record<string, MailProblem>> = {
  [MAILBOX_NOT_FOUND]: "noMailbox",
  [MAIL_NOT_FOUND]: "mailGone",
  // The organization does not grant Mail, or the mail server refuses the user.
  APP_SEC_001: "noAccess",
  STW_SEC_001: "noAccess",
};

/** What the mail server or anything before it answers when it cannot be reached. */
const UNREACHABLE_STATUSES = [502, 503, 504];

/** The reason of a failed request; a request without any answer counts as offline. */
export function mailProblemOf(error: unknown): MailProblem {
  if (!isApiError(error)) return "failed";
  if (error.status === undefined) return "offline";
  if (error.status === 401) return "sessionEnded";
  if (UNREACHABLE_STATUSES.includes(error.status)) return "unreachable";
  return PROBLEM_OF_CODE[error.code ?? ""] ?? "failed";
}
