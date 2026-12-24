import { isApiError } from "@oba/shared/api/axios";
import { mailProblemOf } from "./mail-problem";

/** The texts under `mail.changes.errors`. */
export type ChangeErrorKey =
  | "undoTooLate"
  | "alreadyInBin"
  | "senderRefused"
  | "recipientInvalid"
  | "recipientOutside"
  | "recipientRefused"
  | "notSent"
  | "filesTooLarge"
  | "sendUnclear";

/** The API's own word for a send of which nobody knows whether it happened. */
const SEND_UNCLEAR = "MAIL_UPS_002";

/** Deleting a mail that was deleted elsewhere before. */
const ALREADY_IN_BIN = "MAIL_VAL_010";

const KEY_OF_CODE: Partial<Record<string, ChangeErrorKey>> = {
  MAIL_NOT_002: "undoTooLate",
  [ALREADY_IN_BIN]: "alreadyInBin",
  MAIL_VAL_003: "senderRefused",
  MAIL_VAL_004: "recipientInvalid",
  MAIL_VAL_005: "notSent",
  STW_VAL_001: "filesTooLarge",
  MAIL_VAL_006: "recipientOutside",
  MAIL_VAL_007: "recipientRefused",
  [SEND_UNCLEAR]: "sendUnclear",
};

/** Refusals of a failing mail server that are given before anything is sent. */
const SURELY_NOT_SENT = ["STW_UPS_001", "MAIL_UPS_001"];

/** The addresses the server turned a mail down for. */
export function refusedAddresses(error: unknown): string[] {
  const recipients = isApiError(error) ? error.errorValues?.recipients : null;
  return Array.isArray(recipients) ? recipients.filter((it) => typeof it === "string") : [];
}

/** What the user is told about a refused change; null when only the general reason is known. */
export function changeErrorKey(error: unknown): ChangeErrorKey | null {
  const key = (isApiError(error) && KEY_OF_CODE[error.code ?? ""]) || null;
  const namesAddresses = key === "recipientOutside" || key === "recipientRefused";
  return namesAddresses && refusedAddresses(error).length === 0 ? "notSent" : key;
}

/**
 * Whether a mail may have been sent although the answer says otherwise: the
 * connection broke or something on the way failed after the request had left.
 */
export function isSendUnclear(error: unknown): boolean {
  if (!isApiError(error) || SURELY_NOT_SENT.includes(error.code ?? "")) return false;
  return error.status === undefined || error.status >= 500;
}

/** Whether a change failed because the mail was moved or deleted elsewhere, so the page is old. */
export function isMailElsewhere(error: unknown): boolean {
  return isMailGone(error) || isApiError(error, ALREADY_IN_BIN);
}

/** Whether the mail a change is about is gone. */
export function isMailGone(error: unknown): boolean {
  return mailProblemOf(error) === "mailGone";
}
