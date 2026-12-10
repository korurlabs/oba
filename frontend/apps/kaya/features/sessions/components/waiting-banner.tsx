import { Hand } from "lucide-react";
import { useTranslations } from "next-intl";

import { Markdown } from "@/components/common/markdown";

export type WaitingBannerProps = {
  /** The session's last assistant message, which usually holds the question. */
  message: string | null;
};

/**
 * Tells the user that Claude's turn ended and the session waits for their
 * answer, with the last thing it said.
 */
export function WaitingBanner({ message }: WaitingBannerProps) {
  const t = useTranslations("sessions.waiting");
  return (
    <section
      role="status"
      aria-label={t("title")}
      className="border-warning/60 bg-warning-light flex flex-col gap-3 rounded-xl border p-5"
    >
      <div className="flex flex-wrap items-center gap-2">
        <Hand className="text-warning-text size-5" aria-hidden />
        <h2 className="text-lg font-semibold">{t("title")}</h2>
      </div>
      {message ? (
        <Markdown source={message} className="max-h-64 overflow-y-auto" />
      ) : (
        <p className="text-muted-foreground text-sm">{t("noMessage")}</p>
      )}
    </section>
  );
}
