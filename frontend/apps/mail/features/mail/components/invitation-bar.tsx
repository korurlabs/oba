"use client";

import { useTranslations } from "next-intl";
import { Button } from "@oba/ui/sky/button";
import { MAIN_BUTTON, SIDE_BUTTON } from "@/lib/buttons";
import { useEventWhen } from "@/hooks/use-event-when";
import { cn } from "@/lib/utils";
import { useAnswerInvitation } from "../hooks/use-mail-changes";
import type { Mail } from "../schemas";

export type InvitationBarProps = {
  mailId: string;
  invitation: NonNullable<Mail["invitation"]>;
  onAnswered: () => void;
};

/** When the meeting is, whether the user is free then when that is known, and the two answers. */
export function InvitationBar({ mailId, invitation, onAnswered }: InvitationBarProps) {
  const t = useTranslations("mail.invitation");
  const { days, hours } = useEventWhen()(invitation);
  const { mutate, isPending, mustWait } = useAnswerInvitation();
  const respond = (answer: "accepted" | "declined") => () =>
    mutate({ mailId, answer }, { onSuccess: onAnswered });

  return (
    <section
      aria-label={t("label")}
      className="bg-secondary mx-4 mb-4 flex shrink-0 flex-wrap items-center gap-2 rounded-[18px] px-5 py-[18px]"
    >
      <p className="min-w-52 flex-1 text-[14.5px] leading-normal">
        <span className="font-medium">{hours ? `${days}, ${hours}` : days}</span>
        {/* Without the user's calendar the page cannot tell, and says nothing rather than guess. */}
        {invitation.isFree !== null && (
          <>
            <br />
            <span className="text-muted-foreground text-[13.5px]">
              {invitation.isFree ? t("free") : t("busy")}
            </span>
          </>
        )}
      </p>
      <Button
        variant="ghost"
        size="lg"
        disabled={isPending || mustWait}
        onClick={respond("declined")}
        className={cn(SIDE_BUTTON, "bg-card")}
      >
        {t("decline")}
      </Button>
      <Button
        size="lg"
        disabled={isPending || mustWait}
        onClick={respond("accepted")}
        className={MAIN_BUTTON}
      >
        {t("accept")}
      </Button>
    </section>
  );
}
