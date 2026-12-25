import { isApiError } from "@oba/shared/api/axios";
import { busyUntil } from "@/lib/api/busy";
import { USER_CHANGED } from "@/lib/api/page-user";

/** Why mail could not be shown, as far as the user can do something different about it. */
export type MailProblem =
  | "sessionEnded"
  | "userChanged"
  | "signInRefused"
  | "noAccess"
  | "noMailbox"
  | "mailGone"
  | "offline"
  | "busy"
  | "unreachable"
  | "failed";

/** The user is not in the shared mailbox that was asked for. */
export const MAILBOX_NOT_FOUND = "STW_NOT_001";

/** The sign-in has no mailbox of its own, so no other one opens either. */
export const NO_OWN_MAILBOX = "MAIL_SEC_002";

/** The mail does not exist (any more) or is not the user's. */
export const MAIL_NOT_FOUND = "MAIL_NOT_001";

/**
 * `MAIL_SEC_001` is not here: it refuses an API token, and this app always
 * sends the token of the user's own sign-in.
 */
const PROBLEM_OF_CODE: Partial<Record<string, MailProblem>> = {
  [MAILBOX_NOT_FOUND]: "noMailbox",
  [NO_OWN_MAILBOX]: "noMailbox",
  [MAIL_NOT_FOUND]: "mailGone",
  [USER_CHANGED]: "userChanged",
  // The session was refreshed before this reached the page, so it is Mail that refuses it.
  GEN_AUT_001: "signInRefused",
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
  const known = PROBLEM_OF_CODE[error.code ?? ""];
  if (known) return known;
  if (error.status === 401) return "sessionEnded";
  if (busyUntil(error) !== null) return "busy";
  return UNREACHABLE_STATUSES.includes(error.status) ? "unreachable" : "failed";
}
