import type { NextFetchEvent, NextRequest } from "next/server";
import { NextResponse } from "next/server";
import { proxy } from "@oba/shared/proxy";
import { ACCOUNT_LINKS, appUrl } from "@oba/shared/constants/apps";
import { movedToDriveUrl } from "@/lib/drive-redirect";

// `/` is public so its page can turn a session error from this proxy into a
// sign-in or onboarding redirect that keeps the callbackUrl.
const PUBLIC_ROUTES = ["/"];

const otakProxy = proxy({
  publicRoutes: PUBLIC_ROUTES,
  loginPath: "/api/auth/login",
  authErrorPath: "/",
  // Invitations are answered in the account app, which returns the user to
  // the Otak page they asked for.
  invitationsPath: ACCOUNT_LINKS.invitations,
});

/**
 * Documents and templates moved to Drive. Their old addresses answer with a
 * permanent redirect before the session check, because Drive signs the user in
 * itself. The redirect lives here and not in next.config, whose redirects are
 * fixed at build time: Drive's origin is read from the run-time configuration.
 */
export default function otakAppProxy(request: NextRequest, event: NextFetchEvent) {
  const driveUrl = movedToDriveUrl(request.nextUrl, appUrl("drive"));
  if (driveUrl) return NextResponse.redirect(driveUrl, 308);
  return otakProxy(request, event);
}

// The office editor is served under `/office` on the Otak host: its script,
// frames and file requests carry no Otak session and need no locale. Only
// that exact segment is left out, so a page such as `/officers` still runs here.
export const config = {
  matcher: "/((?!api|_next|_vercel|office(?:/|$)|.*\\..*).*)",
};
