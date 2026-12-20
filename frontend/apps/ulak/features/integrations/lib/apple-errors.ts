import { isApiError } from "@oba/shared/api/axios";

/**
 * The Apple connection error codes that have their own sentence under
 * `integrations.apple.errors`. The API stores and answers only codes, never
 * Apple's message, so these sentences are all the admin reads about a refusal.
 */
export const KNOWN_APPLE_ERRORS = [
  "APL_NOT_001",
  "APL_STA_001",
  "APL_API_005",
  "APL_UPS_001",
  "APL_UPS_002",
  "APL_UPS_003",
  "GEN_API_008",
] as const;

export type KnownAppleError = (typeof KNOWN_APPLE_ERRORS)[number];

export function isKnownAppleError(code: string | null | undefined): code is KnownAppleError {
  return (KNOWN_APPLE_ERRORS as readonly (string | null | undefined)[]).includes(code);
}

/** The code of a refused request when it has its own sentence, else null. */
export function knownAppleErrorOf(error: unknown): KnownAppleError | null {
  return isApiError(error) && isKnownAppleError(error.code) ? error.code : null;
}

/** The largest server token the API accepts; a larger file answers 413 `GEN_API_008`. */
export const ABM_TOKEN_MAX_BYTES = 64 * 1024;

/**
 * Whether a chosen server token may be sent. A file the API would refuse for
 * its size is stopped before the upload, so the admin learns it without a
 * round trip; the API refuses it all the same.
 */
export function isAbmTokenTooLarge(file: Pick<File, "size">): boolean {
  return file.size > ABM_TOKEN_MAX_BYTES;
}

/** The name the API gives the Apple Business certificate download. */
export const ABM_CERTIFICATE_FILE_NAME = "ulak-apple-business-certificate.pem";
