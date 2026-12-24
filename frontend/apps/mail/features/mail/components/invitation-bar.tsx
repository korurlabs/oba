"use client";

import { useTranslations } from "next-intl";
import { useDateFormat } from "@oba/shared/libs/i18n/use-date-format";
import { Button } from "@oba/ui/sky/button";
import { useAnswerInvitation } from "../hooks/use-mail-changes";
import type { Mail } from "../schemas";

export type InvitationBarProps = {
  mailId: string;
  invitation: NonNullable<Mail["invitation"]>;
  onAnswered: () => void;
};

/** When the meeting is, whether the user is free then, and the two answers. */
export function InvitationBar({ mailId, invitation, onAnswered }: InvitationBarProps) {
  const t = useTranslations("mail.invitation");
  const { formatDay, formatTime } = useDateFormat();
  const { mutate, isPending } = useAnswerInvitation();
  const { startsAt, endsAt, isFree } = invitation;
  const respond = (answer: "accepted" | "declined") => () =>
    mutate({ mailId, answer }, { onSuccess: onAnswered });

  return (
    <section
      aria-label={t("label")}
      className="bg-secondary mx-4 mb-4 flex shrink-0 flex-wrap items-center gap-2 rounded-[18px] px-5 py-4"
    >
      <p className="min-w-52 flex-1 text-[14.5px] leading-normal">
        <span className="font-medium">
          {t("when", {
            day: formatDay(startsAt),
            start: formatTime(startsAt),
            end: formatTime(endsAt),
          })}
        </span>
        <br />
        <span className="text-muted-foreground text-[13.5px]">
          {isFree ? t("free") : t("busy")}
        </span>
      </p>
      <Button
        variant="outline"
        size="lg"
        disabled={isPending}
        onClick={respond("declined")}
        className="bg-card"
      >
        {t("decline")}
      </Button>
      <Button
        size="lg"
        disabled={isPending}
        onClick={respond("accepted")}
        className="font-semibold"
      >
        {t("accept")}
      </Button>
    </section>
  );
}
