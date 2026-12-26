import { AxiosError } from "axios";
import { isApiError } from "@oba/shared/api/axios";

/** The user uploaded as much as is allowed in an hour. Trying again in a few seconds does not help. */
export const QUOTA_USED = "STW_API_001";

/** The mail server turned the request away before it passed anything on, so it can go again as it was. */
export const NOT_PASSED_ON = "MAIL_API_001";

/** How long to wait when a busy server names no time. */
const DEFAULT_WAIT_S = 5;
/** Longer than this nobody waits for a button; a proxy on the way can name any time. */
const LONGEST_WAIT_S = 60;

const known = new WeakMap<Error, number>();

/**
 * Until when to wait after the mail server turned a request away because it is
 * busy; null for any other failure. Nothing was done with such a request, so
 * the same one can be sent again after that time. The time counts from the
 * first call for an error, which the API client makes when the answer arrives.
 */
export function busyUntil(error: unknown): number | null {
  // The refusal of a file comes as a file too, so its code cannot be read.
  if (!isApiError(error) || error.status !== 429 || error.code === QUOTA_USED) return null;
  const before = known.get(error);
  if (before !== undefined) return before;
  const { cause } = error;
  const header: unknown =
    cause instanceof AxiosError ? cause.response?.headers["retry-after"] : undefined;
  const seconds = Number(header ?? DEFAULT_WAIT_S);
  const wait = seconds >= 0 ? Math.min(seconds, LONGEST_WAIT_S) : DEFAULT_WAIT_S;
  const until = Date.now() + wait * 1000;
  known.set(error, until);
  return until;
}
