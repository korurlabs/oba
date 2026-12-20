import { isApiError } from "@oba/shared/api/axios";

/**
 * The Apple connection error codes that have their own sentence under
 * `integrations.apple.errors`. The API stores and answers only codes, never
 * Apple's message, so these sentences are all the admin reads about a refusal.
 */
export const KNOWN_APPLE_ERRORS = [
  "APL_NOT_001",
  "APL_STA_001",
  "APL_UPS_001",
  "APL_UPS_002",
  "APL_UPS_003",
] as const;

export type KnownAppleError = (typeof KNOWN_APPLE_ERRORS)[number];

export function isKnownAppleError(code: string | null | undefined): code is KnownAppleError {
  return (KNOWN_APPLE_ERRORS as readonly (string | null | undefined)[]).includes(code);
}

/** The code of a refused request when it has its own sentence, else null. */
export function knownAppleErrorOf(error: unknown): KnownAppleError | null {
  return isApiError(error) && isKnownAppleError(error.code) ? error.code : null;
}
