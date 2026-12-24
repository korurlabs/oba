import { apiErrorText } from "@oba/shared/lib/api-error-text";

/** Refusals of the relation reads that have a text of their own. */
const ERROR_TEXT_KEYS: Partial<Record<string, string>> = {
  OTK_NOT_001: "errors.notFound",
  APP_SEC_001: "errors.noOtakAccess",
  ORG_SEC_003: "errors.forbidden",
};

/**
 * The text a failed relation request shows: a translated text for the
 * refusals the user can act on, else the server's message, else `fallbackKey`.
 * `t` is the `relations` translator.
 */
export function relationErrorText(
  error: unknown,
  t: (key: string) => string,
  fallbackKey: string
): string {
  return apiErrorText(error, t, fallbackKey, ERROR_TEXT_KEYS);
}
