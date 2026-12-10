import type { useTranslations } from "next-intl";
import { z } from "zod";

/** The translator of the `forms` messages, the words of {@link createReasonSchema} and {@link firstIssue}. */
export type FormsTranslator = ReturnType<typeof useTranslations<"forms">>;

/**
 * A reason recorded with an action, such as a review or an override. The
 * limits equal the server's; the server stays the authority.
 */
export function createReasonSchema(t: FormsTranslator) {
  return z.string().trim().min(10, t("reasonTooShort")).max(1000, t("reasonTooLong"));
}

/** The first message of a failed parse, for a form's error line. */
export function firstIssue(t: FormsTranslator, error: z.ZodError): string {
  return error.issues[0]?.message ?? t("checkValues");
}
