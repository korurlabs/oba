import type { NextAuthRequest, Session } from "next-auth";
import createMiddleware from "next-intl/middleware";
import { NextRequest, NextResponse, type NextFetchEvent } from "next/server";
import { auth } from "./src/libs/auth";
import { AuthError } from "./src/libs/auth/types";
import { extractLocale, stripLocale } from "./src/libs/i18n/locale-prefix";
import { routing } from "./src/libs/i18n/routing";
import { ProxyOptions } from "./src/types";

// Example: https://gist.github.com/pangeaos/39b1d95a5131a3849d55fb75d6faf98d
//
// The handler is wrapped with next-auth's `auth()` middleware form, NOT a bare
// `await auth()` call. The wrapper injects the session as `request.auth` and —
// crucially — merges the session Set-Cookie headers into WHATEVER response the
// handler returns (redirects and the next-intl response included). With a bare
// call, a token refresh triggered by the middleware would be thrown away: the
// rotated refresh token never reaches the browser cookie, and the next refresh
// attempt fails against Keycloak (token desync -> forced re-login).
//
// CAUTION: the `auth()` wrapper replaces the request's origin with AUTH_URL, the
// PUBLIC address, before our handler sees it. Redirects to sign-in need that
// address. next-intl must not get it: it writes its `/` -> `/<locale>` rewrite as
// an absolute URL on the origin of the request it is given, and Next.js keeps a
// rewrite inside the process only when that origin equals the one Next.js gave the
// request, which is built from the address the server listens on
// (http(s)://HOSTNAME:PORT) and not from the Host header. Any other origin is a
// foreign address to Next.js: it fetches the page over the network from itself
// and adds the renewed session cookies to the ones the browser sent, so a user
// with two sessions gets past Node's limit for headers and sees an empty 431.
// So the origin is read here, before the wrapper runs. See runIntlMiddleware.
export const proxy = (options?: ProxyOptions) => {
  return (request: NextRequest, event: NextFetchEvent) => {
    const { origin } = request.nextUrl;
    return auth((authRequest) => handleRequest(authRequest, origin, options))(request, event);
  };
};

async function handleRequest(
  request: NextAuthRequest,
  serverOrigin: string,
  options: ProxyOptions | undefined
): Promise<NextResponse | null> {
  const { nextUrl } = request;
  const { loginPath, publicRoutes, authErrorPath, externalLoginUrl } = options || {};

  if ((!loginPath && !externalLoginUrl) || !publicRoutes) {
    return runIntlMiddleware(request, serverOrigin);
  }

  // We NEVER emit locale-prefixed URLs (localePrefix: "never"). next-intl
  // still rewrites `/` -> `/<locale>` INTERNALLY to reach the app/[locale]
  // segment, and because the matcher also matches `/<locale>`, the middleware
  // is re-invoked on that rewrite target. Strip the locale before every
  // routing decision so a re-invoked `/en` is treated as the canonical `/`
  // (its real public/private identity) instead of an unknown private route.
  // Without this, an authenticated `/` loops forever: `/` -> rewrite `/en`
  // -> proxy sees `/en` as private -> runIntlMiddleware -> next-intl 307s
  // `/en` -> `/` -> rewrite `/en` -> ... (ERR_TOO_MANY_REDIRECTS).
  const pathname = stripLocale(nextUrl.pathname);

  const isPublic = isPublicPathname(pathname, publicRoutes);

  // Session for both public and private routes, injected by the wrapper.
  const session = request.auth;
  const isAuthenticated = !!session?.user;

  // If user is authenticated but has an error, redirect to error page
  // But only if we're not already on the error page (to prevent redirect loops)
  if (isAuthenticated && session?.error && authErrorPath) {
    if (session.error === AuthError.UNEXPECTED_ERROR) {
      return runIntlMiddleware(request, serverOrigin);
    }

    // When authErrorPath is an absolute URL (e.g., external auth app),
    // redirect to the external error handler with the error param.
    // The external app (auth app) is responsible for handling the error.
    if (authErrorPath.startsWith("http")) {
      const url = new URL(authErrorPath);
      url.searchParams.set("error", String(session.error));
      url.searchParams.set("callbackUrl", request.nextUrl.href);
      return NextResponse.redirect(url.toString());
    }

    // For local authErrorPath (same app handles the error):
    // If we're on any public route, let the page component handle the error.
    // This prevents redirect loops where the proxy keeps redirecting
    // between error page and other public pages (e.g., /login <-> /).
    if (isPublic) {
      return runIntlMiddleware(request, serverOrigin);
    }

    const isOnAuthErrorPath = pathname === authErrorPath;
    const hasErrorParam = nextUrl.searchParams.get("error") === String(session.error);

    // Redirect if not on error page, or on error page but missing error query param
    if (!isOnAuthErrorPath || !hasErrorParam) {
      const url = new URL(authErrorPath, nextUrl);
      // Preserve explicit error reason for UI handling
      url.searchParams.set("error", String(session.error));
      // Preserve the original deep link so it survives the error round-trip
      // (e.g. for a "retry" that re-initiates sign-in back to where the user was).
      url.searchParams.set("callbackUrl", request.nextUrl.href);
      return NextResponse.redirect(url);
    }
  }

  // If it's a public route, allow access
  if (isPublic) {
    return runIntlMiddleware(request, serverOrigin);
  }

  // For private routes, check authentication
  if (!isAuthenticated) {
    if (externalLoginUrl) {
      // Use the URL API so any pre-baked query string in externalLoginUrl
      // is preserved and our callbackUrl param is set (not appended via a
      // stray "?", which would produce a malformed URL).
      const url = new URL(externalLoginUrl);
      url.searchParams.set("callbackUrl", request.nextUrl.href);
      return NextResponse.redirect(url.toString());
    }
    if (loginPath) {
      // Preserve the original deep link so the local login route (which
      // initiates the Keycloak flow) can return the user here after sign-in.
      const url = new URL(loginPath, nextUrl);
      url.searchParams.set("callbackUrl", request.nextUrl.href);
      return NextResponse.redirect(url);
    }
    return runIntlMiddleware(request, serverOrigin);
  }

  // Guard: pending invitations
  const invitationRedirect = pendingInvitationGuard(session, request, options);
  if (invitationRedirect) return invitationRedirect;

  return runIntlMiddleware(request, serverOrigin);
}

const intlMiddleware = createMiddleware(routing);

// Runs next-intl's middleware, which resolves the locale (path prefix, then
// cookie, then Accept-Language) and rewrites the path to its `[locale]` route.
function runIntlMiddleware(request: NextRequest, serverOrigin: string): NextResponse {
  // With localePrefix "never", next-intl answers every `/<locale>/...` path
  // with a 307 to the unprefixed path and stores the prefix in the locale
  // cookie. That is what a typed or linked `/nl/settings` needs when the user
  // reads another language: they land on `/settings` in Dutch.
  //
  // A prefix that is already the locale of the unprefixed path is served
  // through instead. Such a path is exactly what next-intl rewrites the
  // unprefixed path to; if that rewrite target ever comes back through the proxy
  // as a request of its own, a 307 here sends the browser back to `/`, which
  // rewrites to the same prefixed path again: an endless `/` <-> `/<locale>` loop. The
  // comparison uses the locale next-intl resolves, not whether it writes a
  // cookie, so a client that keeps no cookies cannot loop either. The cost is
  // that a typed prefix in the user's own language stays in the address bar.
  const prefixLocale = extractLocale(request.nextUrl.pathname);
  if (prefixLocale && prefixLocale === localeOfUnprefixedPath(request)) {
    return serveWithLocale(request, prefixLocale);
  }
  return intlMiddleware(withOrigin(request, serverOrigin));
}

// next-intl's server functions read the request locale from this header, which
// its middleware sets on every request it lets through. The `[locale]` route
// segment is not read: without the header the messages fall back to the
// default locale while the segment, and with it `<html lang>`, says otherwise.
const NEXT_INTL_LOCALE_HEADER = "X-NEXT-INTL-LOCALE";

// How NextResponse.next({ request: { headers } }) carries an overridden request
// header to Next.js.
const OVERRIDDEN_LOCALE_HEADER = `x-middleware-request-${NEXT_INTL_LOCALE_HEADER.toLowerCase()}`;

// The locale next-intl gives the same request without its prefix: the locale
// cookie, then Accept-Language, then the default locale.
function localeOfUnprefixedPath(request: NextRequest): string | null {
  const url = request.nextUrl.clone();
  url.pathname = stripLocale(url.pathname);
  const response = intlMiddleware(new NextRequest(url, request));
  return response.headers.get(OVERRIDDEN_LOCALE_HEADER);
}

function serveWithLocale(request: NextRequest, locale: string): NextResponse {
  const headers = new Headers(request.headers);
  headers.set(NEXT_INTL_LOCALE_HEADER, locale);
  return NextResponse.next({ request: { headers } });
}

// The same request on another origin; path, query, method and headers stay.
function withOrigin(request: NextRequest, origin: string): NextRequest {
  const { href, origin: currentOrigin } = request.nextUrl;
  if (origin === currentOrigin) return request;
  return new NextRequest(href.replace(currentOrigin, origin), request);
}

// Public route detection using regex
const isPublicPathname = (
  pathname: string,
  publicRoutes: ProxyOptions["publicRoutes"]
): boolean => {
  // Check exact matches first
  const publicPathnameRegex = RegExp(
    `^(${publicRoutes.flatMap((p) => (p === "/" ? ["", "/"] : p)).join("|")})/?$`,
    "i"
  );

  if (publicPathnameRegex.test(pathname)) {
    return true;
  }

  // Check if pathname starts with any public route (for dynamic routes like /products/[slug])
  // This allows /products and all its sub-routes to be public
  // Note: pathname is already without locale at this point
  for (const route of publicRoutes) {
    // Skip root route for this check
    if (route === "/") continue;

    // Check if pathname starts with the public route
    if (pathname === route || pathname.startsWith(`${route}/`)) {
      return true;
    }
  }

  return false;
};

function pendingInvitationGuard(
  session: Session | null,
  request: NextRequest,
  options: ProxyOptions | undefined
): NextResponse | null {
  const { invitationsPath } = options ?? {};

  // Only fire for authenticated users that have pending invitations
  if (!session?.pendingInvitationIds?.length) return null;

  const now = Date.now();
  const remindLater = session.remindLaterInvitations ?? {};

  // Compute which invitations have no valid remind-later
  const activePending = session.pendingInvitationIds.filter((id) => {
    const remindAt = remindLater[id];
    return !remindAt || remindAt <= now; // expired or never set
  });

  if (activePending.length === 0) return null;

  // Prevent redirect loops: if user is already on the invitations path, pass through
  const pathname = request.nextUrl.pathname;
  const strippedPathname = stripLocale(pathname);
  if (invitationsPath && strippedPathname.startsWith(invitationsPath)) {
    return null;
  }

  // Build redirect URL
  const callbackUrl = request.nextUrl.href;

  if (invitationsPath) {
    // Redirect to the invitations page: a path of this app, or the absolute
    // URL of Ulak for an app that has none. No locale segment: routing is
    // localePrefix "never", so next-intl resolves the user's language from
    // the cookie as it does for every other route.
    const url = new URL(invitationsPath, request.nextUrl);
    url.searchParams.set("callbackUrl", callbackUrl);
    return NextResponse.redirect(url);
  }

  return null;
}
