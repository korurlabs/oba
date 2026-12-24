import { isApiError } from "@oba/shared/api/axios";
import { apiErrorText, validationFieldErrors } from "@oba/shared/lib/api-error-text";

/** Refusals of the outreach endpoints that have a text of their own. */
const ERROR_TEXT_KEYS: Partial<Record<string, string>> = {
  OTK_NOT_001: "errors.relationNotFound",
  OTK_NOT_002: "errors.contactNotFound",
  OTK_NOT_005: "errors.notFound",
  OTK_NOT_006: "errors.senderNotFound",
  OTK_NOT_010: "errors.templateNotFound",
  OTK_NOT_012: "errors.campaignNotFound",
  OTK_STA_011: "errors.notEditable",
  OTK_VAL_004: "errors.sharedMailboxNotFound",
  OTK_VAL_007: "errors.contactWithoutAddress",
  OTK_VAL_008: "errors.attachmentsTooLarge",
  OTK_VAL_014: "errors.actionNotForType",
  OTK_VAL_015: "errors.contactWithoutPhone",
  OTK_VAL_018: "errors.signatureNotUsable",
  OTK_VAL_019: "errors.signatureLanguageMismatch",
  OTK_VAL_020: "errors.testRecipientNotInternal",
  DOC_NOT_001: "errors.signatureNotFound",
  STG_VAL_005: "errors.attachmentDuplicate",
  NTF_UPS_001: "errors.sendFailed",
  AZR_UPS_002: "errors.storageFailed",
  ORG_SEC_003: "errors.forbidden",
  GEN_VAL_001: "errors.validation",
};

/**
 * The server names a nested mail field by its path; the forms show the
 * subject, body and language at the top level.
 */
const FIELD_ALIASES: Partial<Record<string, string>> = {
  "mail.subject": "subject",
  "mail.body": "body",
  "mail.language": "language",
};

/**
 * The text a failed outreach request shows: a translated text for the
 * refusals the user can act on, else the server's message, else
 * `fallbackKey`. `t` is the `outreaches` translator.
 */
export function outreachErrorText(
  error: unknown,
  t: (key: string) => string,
  fallbackKey: string
): string {
  return apiErrorText(error, t, fallbackKey, ERROR_TEXT_KEYS);
}

/**
 * The refusals of a picked signature: no longer a usable SIGNATURE template,
 * in another language than the mail, or gone from the organization. A save
 * that names no other document template can only mean the signature by them.
 */
const SIGNATURE_ERROR_CODES = ["OTK_VAL_018", "OTK_VAL_019", "DOC_NOT_001"] as const;

/**
 * The form fields a refused save names, with the message for each: the
 * campaign for `OTK_NOT_012`, the signature for a refused signature, else the
 * `errorValues` of a 422. `t` is the `outreaches` translator.
 */
export function outreachFieldErrors(
  error: unknown,
  t: (key: string) => string
): Record<string, string> {
  if (isApiError(error, "OTK_NOT_012")) {
    return { campaignId: t("errors.campaignNotFound") };
  }
  for (const code of SIGNATURE_ERROR_CODES) {
    if (isApiError(error, code)) {
      return { signatureTemplateId: outreachErrorText(error, t, "errors.validation") };
    }
  }
  return validationFieldErrors(error, FIELD_ALIASES);
}
