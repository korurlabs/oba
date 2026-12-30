import { sanitizeCallbackUrl } from "@oba/shared/libs/auth/callback-url";

/**
 * The page to return to after signing in, or null when the value is not a
 * path on this site. The other apps may also return to a trusted address of
 * another app; Skills only ever returns to its own pages.
 */
export function safeCallbackPath(value: string | null): string | null {
  if (value === null || !value.startsWith("/")) {
    return null;
  }
  return sanitizeCallbackUrl(value) ?? null;
}
