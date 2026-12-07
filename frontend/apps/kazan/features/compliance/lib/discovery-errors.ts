import { isApiError } from "@oba/shared/api/axios";
import { ASSET_REVIEW_ERROR_CODES, DISCOVERY_SYNC_ERROR_CODES } from "../schemas";

export type AssetReviewErrorKey = keyof typeof ASSET_REVIEW_ERROR_CODES;
export type DiscoverySyncErrorKey = keyof typeof DISCOVERY_SYNC_ERROR_CODES;

function errorKeyOf<K extends string>(codes: Record<K, string>, error: unknown): K | null {
  if (!isApiError(error) || !error.code) return null;
  for (const [key, code] of Object.entries(codes) as [K, string][]) {
    if (code === error.code) return key;
  }
  return null;
}

/**
 * The `assets.review.errors` key of a refused review, or null for any other
 * failure, which the caller reports with the server's own message.
 */
export function assetReviewErrorKey(error: unknown): AssetReviewErrorKey | null {
  return errorKeyOf(ASSET_REVIEW_ERROR_CODES, error);
}

/**
 * The `assets.discovery.errors` key of a refused sync, or null for any other
 * failure. A 429 counts as the cooldown even without its code, since a
 * proxy may answer it without the error envelope.
 */
export function discoverySyncErrorKey(error: unknown): DiscoverySyncErrorKey | null {
  if (isApiError(error) && error.status === 429) return "cooldown";
  return errorKeyOf(DISCOVERY_SYNC_ERROR_CODES, error);
}

/**
 * The `Retry-After` header of the response a refused request carried, read
 * from the HTTP client's error kept as the cause; header names arrive in any
 * case, so the lookup ignores it.
 */
function retryAfterHeader(error: unknown): unknown {
  const cause = error instanceof Error ? error.cause : undefined;
  if (!cause || typeof cause !== "object" || !("response" in cause)) return undefined;
  const response = cause.response;
  if (!response || typeof response !== "object" || !("headers" in response)) return undefined;
  const headers = response.headers;
  if (!headers || typeof headers !== "object") return undefined;
  for (const [name, value] of Object.entries(headers)) {
    if (name.toLowerCase() === "retry-after") return value;
  }
  return undefined;
}

/**
 * The seconds to wait before a refused request may be sent again, from its
 * `Retry-After` header (seconds, or an HTTP date measured against `now`), or
 * null when the response carried none the browser may read. A refusal of a
 * sync carries the wait only there; its body has no values.
 */
export function retryAfterSeconds(error: unknown, now: number = Date.now()): number | null {
  const header = retryAfterHeader(error);
  if (typeof header !== "string" && typeof header !== "number") return null;
  const value = String(header).trim();
  if (value === "") return null;
  if (/^\d+$/.test(value)) return Number(value);
  const at = Date.parse(value);
  if (Number.isNaN(at)) return null;
  return Math.max(0, Math.ceil((at - now) / 1000));
}

const SECONDS_PER_MINUTE = 60;

export type SyncCooldownMessage =
  | { key: "cooldown" }
  | { key: "cooldownSeconds"; seconds: number }
  | { key: "cooldownMinutes"; minutes: number };

/**
 * How the refusal of a sync in its cooldown names the wait: seconds under a
 * minute, whole minutes rounded up from there, or no figure when the browser
 * could not read `Retry-After`.
 */
export function syncCooldownMessage(seconds: number | null): SyncCooldownMessage {
  if (seconds === null) return { key: "cooldown" };
  if (seconds < SECONDS_PER_MINUTE)
    return { key: "cooldownSeconds", seconds: Math.max(1, seconds) };
  return { key: "cooldownMinutes", minutes: Math.ceil(seconds / SECONDS_PER_MINUTE) };
}
