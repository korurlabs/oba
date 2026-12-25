import type { Session } from "next-auth";
import { getSession } from "next-auth/react";

/**
 * The session for a request made in the browser, read from `/api/auth/session`.
 *
 * Every API call needs the access token and the selected organization, and
 * next-auth's `getSession()` asks the server each time it is called, so a page
 * that starts twenty queries at once sent twenty session requests. Calls made
 * while a read is under way now wait for that read instead of starting their
 * own; nothing is kept once it ends, so the next call reads the session
 * afresh, exactly as before. A token refresh or an organization switch
 * therefore shows in the first read that starts after it.
 *
 * A session change (an organization switch or a refresh in this tab or
 * another, a sign-out) is announced on next-auth's broadcast channel; a read
 * under way then is not shared any further, so a call made after the change
 * never gets the session from before it.
 */

let inFlight: Promise<Session | null> | null = null;
let listening = false;

/** Whether API calls can be made for this session: the browser has the token, or the app's server does. */
export function holdsAccessToken(session: Session | null | undefined): boolean {
  return Boolean(session?.accessToken || session?.tokenOnServer);
}

/** Stops sharing the read under way: the next call starts its own. */
export function forgetSessionReadInFlight(): void {
  inFlight = null;
}

function listenForSessionChanges(): void {
  if (listening || typeof BroadcastChannel === "undefined") return;
  listening = true;
  // A channel object of our own receives what next-auth posts from its own,
  // in this tab and in the others.
  new BroadcastChannel("next-auth").addEventListener("message", forgetSessionReadInFlight);
}

/**
 * Reads the session in the browser, sharing a read that is already under way.
 * Like `getSession({ broadcast: false })`, it tells no other tab.
 */
export function getClientSession(
  read: () => Promise<Session | null> = () => getSession({ broadcast: false })
): Promise<Session | null> {
  listenForSessionChanges();
  if (inFlight) return inFlight;
  const request: Promise<Session | null> = read().finally(() => {
    if (inFlight === request) inFlight = null;
  });
  inFlight = request;
  return request;
}
