"use client";

import { useTranslations } from "next-intl";
import { isApiError } from "@oba/shared/api/axios";
import { submitLogout } from "@oba/shared/libs/auth/logout-client";
import { LoadError } from "@oba/ui/sky/page-states";
import { loginPath } from "@/lib/routes";
import { MAILBOX_NOT_FOUND, mailProblemOf } from "../lib/mail-problem";

export type MailLoadErrorProps = {
  error: unknown;
  onRetry: () => void;
  /** Whether a mailbox a team shares was asked for, and not the user's own. */
  isSharedMailbox?: boolean;
};

/** Back to the page in view after the sign-in. */
function signInAgain(): void {
  const { pathname, search } = window.location;
  window.location.href = loginPath(`${pathname}${search}`);
}

/**
 * Says why mail or the calendar could not be loaded and what helps. It stands
 * where the content would be, so a failure never looks like an empty mailbox.
 */
export function MailLoadError({ error, onRetry, isSharedMailbox = false }: MailLoadErrorProps) {
  const t = useTranslations("problems");
  const problem = mailProblemOf(error);
  const text = isSharedMailbox && isApiError(error, MAILBOX_NOT_FOUND) ? "notInMailbox" : problem;
  // A refused sign-in still has a healthy session, and the sign-in page sends
  // that straight back here. Only without the session a new sign-in follows.
  const signIn =
    problem === "sessionEnded"
      ? signInAgain
      : problem === "signInRefused"
        ? submitLogout
        : undefined;

  return (
    <LoadError
      title={t(`${text}.title`)}
      message={t(`${text}.hint`)}
      retryLabel={signIn ? t("signIn") : t("retry")}
      onRetry={signIn ?? onRetry}
    />
  );
}

/** What is shown is from an earlier answer, because the last one did not come. */
export function MailRefreshError({ onRetry }: { onRetry: () => void }) {
  const t = useTranslations("problems");
  return (
    <p role="status" className="text-muted-foreground px-3 pt-1 pb-2 text-[13px]">
      {t("notRefreshed")}{" "}
      <button
        type="button"
        onClick={onRetry}
        className="text-link underline underline-offset-[3px]"
      >
        {t("retry")}
      </button>
    </p>
  );
}
