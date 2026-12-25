import { proxy as obaProxy } from "@oba/shared/proxy";
import { NextRequest, type NextFetchEvent } from "next/server";
import { contentSecurityPolicy, createNonce, NONCE_HEADER } from "@/lib/content-security-policy";

// `/` is public so its page can turn a session error from this proxy into a
// sign-in or onboarding redirect that keeps the callbackUrl.
const PUBLIC_ROUTES = ["/"];

const sessionProxy = obaProxy({
  publicRoutes: PUBLIC_ROUTES,
  loginPath: "/api/auth/login",
  authErrorPath: "/",
  // No invitationsPath: invitations are answered in the account app, whose
  // answer reaches its own session and not Mail's. Mail would send the user
  // back there again and again.
});

/**
 * Adds the content security policy to every page. Next.js reads the nonce from
 * the policy on the request and puts it on its own script tags; the response
 * header is what the browser enforces.
 */
export default async function proxy(request: NextRequest, event: NextFetchEvent) {
  const nonce = createNonce();
  const policy = contentSecurityPolicy(nonce, process.env.AUTH_KEYCLOAK_ISSUER);
  const headers = new Headers(request.headers);
  headers.set("Content-Security-Policy", policy);
  headers.set(NONCE_HEADER, nonce);

  const response = await sessionProxy(new NextRequest(request, { headers }), event);
  response?.headers.set("Content-Security-Policy", policy);
  return response;
}

export const config = {
  // Files are named one by one. Skipping every address with a dot would also
  // skip pages, such as /en/inbox.x, which would then open without the policy
  // and keep going without it while the user moves on inside the app.
  matcher: "/((?!(?:api|_next|_vercel)(?:/|$)|(?:icon\\.svg|favicon\\.ico)$).*)",
};
