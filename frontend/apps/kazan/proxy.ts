import type { NextFetchEvent, NextRequest } from "next/server";
import { NextResponse } from "next/server";
import { proxy } from "@oba/shared/proxy";
import { ACCOUNT_LINKS, appUrl } from "@oba/shared/constants/apps";
import { movedToChatUrl } from "@/lib/chat-redirect";

const PUBLIC_ROUTES = ["/"];

const kazanProxy = proxy({
  publicRoutes: PUBLIC_ROUTES,
  loginPath: "/api/auth/login",
  authErrorPath: "/",
  // Invitations are answered in the account app, which returns the user to
  // the Kazan page they asked for.
  invitationsPath: ACCOUNT_LINKS.invitations,
});

/**
 * The chat moved to the Chat app. Its old addresses answer with a permanent
 * redirect before the session check, because Chat signs the user in itself.
 * The redirect lives here and not in next.config, whose redirects are fixed
 * at build time: Chat's origin is read from the run-time configuration.
 */
export default function kazanAppProxy(request: NextRequest, event: NextFetchEvent) {
  const chatUrl = movedToChatUrl(request.nextUrl, appUrl("chat"));
  if (chatUrl) return NextResponse.redirect(chatUrl, 308);
  return kazanProxy(request, event);
}

export const config = {
  matcher: "/((?!api|_next|_vercel|.*\\..*).*)",
};
