"use client";

import { useTranslations } from "next-intl";
import { toast } from "sonner";
import { submitLogout } from "@oba/shared/libs/auth/logout-client";
import { loginPath } from "@/lib/routes";
import { canKeepUnsent, keepOverSignOut } from "../lib/kept-unsent";
import type { MailProblem } from "../lib/mail-problem";

/** Back to the page in view after the sign-in. */
function signInAgain(): void {
  const { pathname, search } = window.location;
  window.location.href = loginPath(`${pathname}${search}`);
}

/**
 * Ends the session first: a sign-in that Mail refuses still has a healthy one,
 * and the sign-in page sends that straight back here. What the user is writing
 * waits in the tab until they are back.
 */
function signInAfresh(): void {
  keepOverSignOut();
  submitLogout();
}

/**
 * The way back for a problem that only a new sign-in solves, or undefined for
 * any other problem. The sign-in loads the page again. Where the tab cannot
 * keep unsent text, the user hears it while the text is still on the screen to
 * copy.
 */
export function useSignInAgain(): (problem: MailProblem) => (() => void) | undefined {
  const t = useTranslations("problems");
  return (problem) => {
    const leave =
      problem === "sessionEnded"
        ? signInAgain
        : problem === "signInRefused"
          ? signInAfresh
          : undefined;
    if (!leave) return undefined;
    return () => {
      if (canKeepUnsent()) return leave();
      toast.error(t("unsentNotKept"), {
        duration: Infinity,
        action: { label: t("signInAnyway"), onClick: leave },
      });
    };
  };
}
