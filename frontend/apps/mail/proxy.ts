import { proxy } from "@oba/shared/proxy";

// `/` is public so its page can turn a session error from this proxy into a
// sign-in or onboarding redirect that keeps the callbackUrl.
const PUBLIC_ROUTES = ["/"];

export default proxy({
  publicRoutes: PUBLIC_ROUTES,
  loginPath: "/api/auth/login",
  authErrorPath: "/",
  // No invitationsPath: invitations are answered in the account app, whose
  // answer reaches its own session and not Mail's. Mail would send the user
  // back there again and again.
});

export const config = {
  matcher: "/((?!api|_next|_vercel|.*\\..*).*)",
};
