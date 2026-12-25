import { getToken } from "next-auth/jwt";
import { NextRequest } from "next/server";
import { handlers } from "./index";
import { sessionCookieName } from "./session-cookie";
import { isTokenValid } from "./token-expiry";
import { AuthError } from "./types";

/** The access token of a signed-in request, and the cookies that store it when it was just renewed. */
export interface RequestToken {
  accessToken: string;
  setCookies: string[];
}

/**
 * Reads the access token of a request inside a route handler, renewing an
 * expired one. Resolves to null when the user has to sign in.
 *
 * `auth()` cannot be used for this: called in a route handler it renews the
 * token but drops the cookie that stores the new one. Auth.js's own session
 * handler returns that cookie, and requests that arrive together share one
 * renewal (see ./token-refresh).
 *
 * The cookie is handed on only after a renewal. Auth.js writes it on every
 * read, and a slow API call that ends after the user switched organization
 * would then put the previous organization back into the session. A failed
 * renewal writes nothing either: the browser's next session read reports it.
 */
export async function readRequestToken(request: NextRequest): Promise<RequestToken | null> {
  const cookieName = sessionCookieName(process.env.AUTH_URL);
  const token = await getToken({
    req: request,
    secret: process.env.AUTH_SECRET,
    cookieName,
    salt: cookieName,
  });
  if (!token) return null;
  if (token.accessToken && isTokenValid(token)) {
    return { accessToken: token.accessToken, setCookies: [] };
  }

  const response = await handlers.GET(
    new NextRequest(new URL("/api/auth/session", request.nextUrl.origin), {
      headers: { cookie: request.headers.get("cookie") ?? "" },
    })
  );
  if (!response.ok) {
    throw new Error(`The session could not be read: Auth.js answered ${response.status}`);
  }
  const session = await response.json();
  if (!session?.accessToken || session.error === AuthError.REFRESH_TOKEN_ERROR) return null;
  return { accessToken: session.accessToken, setCookies: response.headers.getSetCookie() };
}
