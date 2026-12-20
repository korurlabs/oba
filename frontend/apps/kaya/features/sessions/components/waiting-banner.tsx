import { Hand } from "lucide-react";
import { useTranslations } from "next-intl";

import { Markdown } from "@/components/common/markdown";

export type WaitingBannerProps = {
  /** The session's last assistant message, which usually holds the question. */
  message: string | null;
  /** The reader is the session's own user, the only one who can answer it. */
  ownSession: boolean;
  /** The session's user, whose reply the session waits for. */
  userName: string | null;
};

/**
 * Tells that Claude's turn ended and the session waits for a reply, with the
 * last thing it said. Only the session's user can reply, so the title names
 * them to anyone else.
 */
export function WaitingBanner({ message, ownSession, userName }: WaitingBannerProps) {
  const t = useTranslations("sessions.waiting");
  const title = ownSession
    ? t("title")
    : userName
      ? t("titleOther", { user: userName })
      : t("titleUnknown");
  return (
    <section
      role="status"
      aria-label={title}
      className="border-warning/60 bg-warning-light flex flex-col gap-3 rounded-xl border p-5"
    >
      <div className="flex flex-wrap items-center gap-2">
        <Hand className="text-warning-text size-5" aria-hidden />
        <h2 className="text-lg font-semibold">{title}</h2>
      </div>
      {message ? (
        <Markdown source={message} className="max-h-64 overflow-y-auto" />
      ) : (
        <p className="text-muted-foreground text-sm">{t("noMessage")}</p>
      )}
    </section>
  );
}
