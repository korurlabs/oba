"use client";

import { useTranslations } from "next-intl";
import { toast } from "sonner";
import { isApiError } from "@oba/shared/api/axios";
import { submitLogout } from "@oba/shared/libs/auth/logout-client";
import { LoadError } from "@oba/ui/sky/page-states";
import { useSecondsUntil } from "@/hooks/use-seconds-until";
import { busyUntil } from "@/lib/api/busy";
import { loginPath } from "@/lib/routes";
import { canKeepUnsent, keepOverSignOut } from "../lib/kept-unsent";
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
 * Ends the session first: a sign-in that Mail refuses still has a healthy one,
 * and the sign-in page sends that straight back here. What the user is writing
 * waits in the tab until they are back.
 */
function signInAfresh(): void {
  keepOverSignOut();
  submitLogout();
}

/**
 * Says why mail or the calendar could not be loaded and what helps. It stands
 * where the content would be, so a failure never looks like an empty mailbox.
 */
export function MailLoadError({ error, onRetry, isSharedMailbox = false }: MailLoadErrorProps) {
  const t = useTranslations("problems");
  const problem = mailProblemOf(error);
  const text = isSharedMailbox && isApiError(error, MAILBOX_NOT_FOUND) ? "notInMailbox" : problem;
  const wait = useSecondsUntil(busyUntil(error));
  const leave =
    problem === "sessionEnded"
      ? signInAgain
      : problem === "signInRefused"
        ? signInAfresh
        : undefined;
  // The sign-in loads the page again. Where the tab cannot keep unsent text,
  // the user hears it while the text is still on the screen to copy.
  const signIn =
    leave &&
    (() => {
      if (canKeepUnsent()) return leave();
      toast.error(t("unsentNotKept"), {
        duration: Infinity,
        action: { label: t("signInAnyway"), onClick: leave },
      });
    });

  return (
    <LoadError
      title={t(`${text}.title`)}
      message={t(`${text}.hint`)}
      retryLabel={signIn ? t("signIn") : wait > 0 ? t("retryIn", { seconds: wait }) : t("retry")}
      onRetry={() => {
        if (signIn) signIn();
        // A busy server would only turn the request away again.
        else if (wait === 0) onRetry();
      }}
    />
  );
}

/** What is shown is from an earlier answer, because the last one did not come. */
export function MailRefreshError({ error, onRetry }: { error: Error; onRetry: () => void }) {
  const t = useTranslations("problems");
  const wait = useSecondsUntil(busyUntil(error));
  return (
    <p role="status" className="text-muted-foreground px-3 pt-1 pb-2 text-[13px]">
      {t("notRefreshed")}{" "}
      <button
        type="button"
        onClick={onRetry}
        disabled={wait > 0}
        className="text-link underline underline-offset-[3px] disabled:opacity-50"
      >
        {t("retry")}
      </button>
    </p>
  );
}
