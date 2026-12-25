import { proxy } from "@oba/shared/proxy";
import { ACCOUNT_LINKS } from "@oba/shared/constants/apps";

// `/` is public so its page can turn a session error from this proxy into a
// sign-in or onboarding redirect that keeps the callbackUrl.
const PUBLIC_ROUTES = ["/"];

export default proxy({
  publicRoutes: PUBLIC_ROUTES,
  loginPath: "/api/auth/login",
  authErrorPath: "/",
  // Invitations are answered in the account app, which returns the user to
  // the Drive page they asked for.
  invitationsPath: ACCOUNT_LINKS.invitations,
});

// The office editor is served under `/office` on the Drive host: its script,
// frames and file requests carry no Drive session and need no locale. Only
// that exact segment is left out, so a page such as `/officers` still runs here.
export const config = {
  matcher: "/((?!api|_next|_vercel|office(?:/|$)|.*\\..*).*)",
};
