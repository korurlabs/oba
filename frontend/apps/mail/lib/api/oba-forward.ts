import type { NextRequest } from "next/server";
import { appOrigin } from "@oba/shared/libs/auth/app-origin";
import { OBA_API_PATH } from "@/lib/routes";

/**
 * The requests Mail's browser code may send outside the mail endpoints, by
 * exact path. Only what Mail uses is listed, so that an injected script could
 * not, for example, disable the account with DELETE /users/me. The API may
 * also be reached at an address inside the cluster, where nothing else keeps a
 * browser away from its internal endpoints.
 */
const API_METHODS = new Map([
  ["/users/me", ["GET", "PUT"]],
  // The notifications bell in the top bar.
  ["/inbox/notifications", ["GET"]],
  ["/inbox/notifications/unread-count", ["GET"]],
  ["/inbox/notifications/read-all", ["PUT"]],
]);

/** The bell marks one notification read by its id, a GUID, so the path holds one plain segment more. */
const NOTIFICATION_READ =
  /^\/inbox\/notifications\/[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}\/read$/i;

/**
 * A path of the mail endpoints, which are open to every method. A segment is
 * never empty, "." or "..", and never holds an encoded dot, slash, backslash,
 * percent sign, semicolon or control character, which the API could read as
 * another path than the one checked here.
 */
const MAIL_PATH = new RegExp(
  "^/mail(?:/(?!\\.{1,2}(?:/|$))" +
    "(?:[\\w.~!$&'()*+,=:@-]|%(?!2e|2f|5c|25|3b|[01][0-9a-f]|7f)[0-9a-f]{2})+)*$",
  "i"
);

/** Everything else a browser sends stays behind, above all Cookie and Authorization. */
const REQUEST_HEADERS = [
  "accept",
  "accept-language",
  "content-length",
  "content-type",
  "if-match",
  "if-modified-since",
  "if-none-match",
  "if-range",
  "range",
  "x-organization-id",
];

/** Everything else the API sends stays behind, above all Set-Cookie. Next.js drops Content-Length by itself. */
const RESPONSE_HEADERS = [
  "accept-ranges",
  "cache-control",
  "content-disposition",
  "content-language",
  "content-range",
  "content-type",
  "etag",
  "last-modified",
  "retry-after",
];

/** What a browser may use an answer for. Loading one as a script, style sheet, worker or frame is refused. */
const FETCH_DESTINATIONS = ["empty", "document", "image"];

/**
 * Whether Mail's own page made this request. The session cookie also travels
 * with requests of the other apps on the same parent domain, so "same-site" is
 * not enough. A request with neither header is refused: no current browser
 * leaves both out.
 */
export function isFromMail(request: NextRequest): boolean {
  const origin = request.headers.get("origin");
  const fetchSite = request.headers.get("sec-fetch-site");
  const destination = request.headers.get("sec-fetch-dest");
  if (origin === null && fetchSite === null) return false;
  return (
    (origin === null || origin === appOrigin(request)) &&
    (fetchSite === null || fetchSite === "same-origin") &&
    (destination === null || FETCH_DESTINATIONS.includes(destination))
  );
}

/** The address in the API a request is for, or null when Mail may not send it. */
export function apiTarget(request: NextRequest, apiBaseUrl: string): URL | null {
  const { pathname, search } = request.nextUrl;
  if (!pathname.startsWith(`${OBA_API_PATH}/`)) return null;
  const path = pathname.slice(OBA_API_PATH.length);
  const isListed =
    API_METHODS.get(path)?.includes(request.method) ||
    (request.method === "PUT" && NOTIFICATION_READ.test(path));
  if (!MAIL_PATH.test(path) && !isListed) return null;
  const base = new URL(apiBaseUrl);
  return new URL(`${base.origin}${base.pathname.replace(/\/+$/, "")}${path}${search}`);
}

export function apiRequestHeaders(request: NextRequest, accessToken: string): Headers {
  const headers = pickHeaders(request.headers, REQUEST_HEADERS);
  headers.set("Authorization", `Bearer ${accessToken}`);
  // A compressed answer would be unpacked here, and its ranges would no longer match the bytes.
  headers.set("Accept-Encoding", "identity");
  return headers;
}

/**
 * The answer's headers for the browser. The answer is served from Mail's own
 * origin, so an attachment somebody mailed must not run there as a page:
 * nosniff and the sandbox stop that.
 */
export function browserResponseHeaders(apiHeaders: Headers): Headers {
  const headers = pickHeaders(apiHeaders, RESPONSE_HEADERS);
  if (!headers.has("cache-control")) headers.set("Cache-Control", "private, no-store");
  headers.set("X-Content-Type-Options", "nosniff");
  headers.set("Content-Security-Policy", "default-src 'none'; frame-ancestors 'none'; sandbox");
  return headers;
}

function pickHeaders(source: Headers, names: string[]): Headers {
  const picked = new Headers();
  for (const name of names) {
    const value = source.get(name);
    if (value !== null) picked.set(name, value);
  }
  return picked;
}
