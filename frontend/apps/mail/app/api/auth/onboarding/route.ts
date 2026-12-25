import { redirect } from "next/navigation";
import type { NextRequest } from "next/server";
import { sanitizeCallbackUrl, unstable_update } from "@oba/shared/libs/auth";
import { AuthError } from "@oba/shared/libs/auth/types";
import { ACCOUNT_LINKS, accountOnboardingUrl, appUrl } from "@oba/shared/constants/apps";
import { loginPath, onboardingPath } from "@/lib/routes";

/**
 * Sends a user who still has to onboard to the account app, and one who has
 * done so on to `callbackUrl`.
 *
 * The account app records the finished onboarding in its own session, which
 * Mail does not read. Mail's session is therefore read again from the API
 * first; without that, Mail would return the user to onboarding and account
 * would return them to Mail, endlessly. For the same reason account returns
 * the user to this route and not to the page itself: the page would still find
 * the old session, and the user would lose the address they asked for. This is
 * a route because a page cannot write the session cookie.
 */
export async function GET(request: NextRequest): Promise<Response> {
  const callbackUrl = sanitizeCallbackUrl(request.nextUrl.searchParams.get("callbackUrl")) ?? "/";
  const session = await unstable_update({});

  if (!session?.user || session.error === AuthError.REFRESH_TOKEN_ERROR) {
    redirect(loginPath(callbackUrl));
  }
  if (session.error) {
    // The API did not say whether the user has onboarded. Account shows them
    // where they stand and does not return them here, so this cannot loop.
    console.error("[mail] onboarding check failed, the user goes to account:", session.error);
    redirect(ACCOUNT_LINKS.profile);
  }
  if (session.userStatus === "PENDING_ONBOARDING") {
    redirect(accountOnboardingUrl(onboardingPath(callbackUrl), appUrl("mail")));
  }
  redirect(callbackUrl);
}
