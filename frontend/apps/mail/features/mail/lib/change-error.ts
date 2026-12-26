import { isApiError } from "@oba/shared/api/axios";
import type { ApiResponse } from "@oba/shared/schema";
import { z } from "zod";
import { MAX_RECIPIENTS, SendOutcome, sentAnswerSchema, type SentAnswer } from "../schemas";
import { mailProblemOf } from "./mail-problem";

/** The texts under `mail.changes.errors`. */
export type ChangeErrorKey =
  | "undoTooLate"
  | "notPutBack"
  | "alreadyInBin"
  | "noInvitation"
  | "senderRefused"
  | "recipientInvalid"
  | "recipientsInvalid"
  | "tooManyRecipients"
  | "recipientOutside"
  | "recipientRefused"
  | "notSent"
  | "sendUnclear"
  | "filesTooLarge"
  | "fileGone"
  | "mailboxFull"
  | "mailTooLarge";

/** The API's own word for a send of which nobody knows whether it happened. */
const SEND_UNCLEAR = "MAIL_UPS_002";

/** The undo stopped the mail, but somebody had moved or deleted it by then. */
const NOT_PUT_BACK = "MAIL_STA_001";

/** Deleting a mail that was deleted elsewhere before. */
const ALREADY_IN_BIN = "MAIL_VAL_010";

/** The invitation of an answer or its undo is gone: the event was deleted or the user taken off it. */
const NO_INVITATION = "MAIL_NOT_004";

const KEY_OF_CODE: Partial<Record<string, ChangeErrorKey>> = {
  MAIL_NOT_002: "undoTooLate",
  [NOT_PUT_BACK]: "notPutBack",
  [ALREADY_IN_BIN]: "alreadyInBin",
  [NO_INVITATION]: "noInvitation",
  MAIL_VAL_003: "senderRefused",
  MAIL_VAL_004: "recipientInvalid",
  MAIL_VAL_005: "notSent",
  MAIL_VAL_013: "tooManyRecipients",
  [SEND_UNCLEAR]: "sendUnclear",
  // Trying again cannot help with these, so the user is told what does.
  STW_VAL_001: "filesTooLarge",
  STW_VAL_002: "fileGone",
  STW_VAL_003: "mailboxFull",
  GEN_API_008: "mailTooLarge",
};

/** Refusals of a failing mail server that are given before anything is sent. */
const SURELY_NOT_SENT = ["STW_UPS_001", "MAIL_UPS_001"];

/** A mail that was not sent, although the API answered without an error. */
export class MailNotSentError extends Error {
  constructor(
    readonly key: ChangeErrorKey,
    readonly addresses: string[] = []
  ) {
    super(`The mail was not sent: ${key}`);
  }
}

/** Fails for an answer that does not say "sent", so the text and the draft stay as after any refusal. */
export function ensureSent(response: ApiResponse<unknown>): ApiResponse<SentAnswer> {
  const answer = sentAnswerSchema.safeParse(response.data);
  // Only an answer this page can read proves that nobody got the mail.
  if (!answer.success) throw new MailNotSentError("sendUnclear");
  const { outcome, refusedRecipients } = answer.data;
  if (outcome === SendOutcome.sent) return { ...response, data: answer.data };
  throw new MailNotSentError(refusedRecipients.length > 0 ? outcome : "notSent", refusedRecipients);
}

const recipientRefusalSchema = z.object({
  recipients: z.string().array().optional(),
  limit: z.number().int().positive().optional(),
});

/** The addresses a refused send names, and the most recipients the server takes. */
export function recipientRefusalOf(error: unknown): { addresses: string[]; most: number } {
  if (error instanceof MailNotSentError)
    return { addresses: error.addresses, most: MAX_RECIPIENTS };
  const values = recipientRefusalSchema.safeParse(isApiError(error) ? error.errorValues : null);
  const { recipients = [], limit = MAX_RECIPIENTS } = values.success ? values.data : {};
  return { addresses: recipients, most: limit };
}

/** What the user is told about a refused change; null when only the general reason is known. */
export function changeErrorKey(error: unknown): ChangeErrorKey | null {
  if (error instanceof MailNotSentError) return error.key;
  const key = (isApiError(error) && KEY_OF_CODE[error.code ?? ""]) || null;
  // Several invalid addresses are named, so the user knows which ones to correct.
  return key === "recipientInvalid" && recipientRefusalOf(error).addresses.length > 0
    ? "recipientsInvalid"
    : key;
}

/**
 * Whether a mail may have been sent although the answer says otherwise: the
 * connection broke or something on the way failed after the request had left.
 */
export function isSendUnclear(error: unknown): boolean {
  if (error instanceof MailNotSentError) return error.key === "sendUnclear";
  if (!isApiError(error) || SURELY_NOT_SENT.includes(error.code ?? "")) return false;
  return error.status === undefined || error.status >= 500;
}

/** Whether an undo kept a mail from being sent, but could not put it back where it was. */
export function isNotPutBack(error: unknown): boolean {
  return isApiError(error, NOT_PUT_BACK);
}

/** Whether a change failed because the mail was moved or deleted elsewhere, so the page is old. */
export function isMailElsewhere(error: unknown): boolean {
  return isMailGone(error) || isApiError(error, ALREADY_IN_BIN) || isApiError(error, NO_INVITATION);
}

/** Whether the mail a change is about is gone. */
export function isMailGone(error: unknown): boolean {
  return mailProblemOf(error) === "mailGone";
}
