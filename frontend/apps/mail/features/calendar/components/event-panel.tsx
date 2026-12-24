"use client";

import { useTranslations } from "next-intl";
import { useDateFormat } from "@oba/shared/libs/i18n/use-date-format";
import { Button } from "@oba/ui/sky/button";
import { MailAvatar } from "@/features/mail/components/mail-avatar";
import { useAnswerInvitation } from "@/features/mail/hooks/use-mail-changes";
import type { CalendarEvent } from "../schemas";

/** The picked event, and the answer to it while its invitation is still open. */
export function EventPanel({ event }: { event: CalendarEvent }) {
  const t = useTranslations("calendar");
  const { formatDay, formatTime } = useDateFormat();
  const { mutate, isPending } = useAnswerInvitation();
  const { invitation } = event;
  const label = "text-muted-foreground mt-6 text-[13.5px] font-medium";

  return (
    <>
      <h2 className="text-[19px] leading-[1.35]">{event.title}</h2>
      <p className="text-muted-foreground mt-2 text-sm leading-[1.6]">
        {formatDay(event.startsAt)}
        <br />
        {t("time", { start: formatTime(event.startsAt), end: formatTime(event.endsAt) })}
        <br />
        {t(`places.${event.place}`)}
      </p>
      <h3 className={label}>{t("people")}</h3>
      <ul>
        {event.people.map((name) => (
          <li key={name} className="mt-2.5 flex items-center gap-3 text-sm">
            <MailAvatar name={name} className="size-[30px] rounded-[10px] text-[11px]" />
            {name}
          </li>
        ))}
      </ul>
      <h3 className={label}>{t("notes")}</h3>
      <p className="mt-2 text-sm leading-[1.6]">{event.notes}</p>
      {invitation?.answer === null && (
        <div className="mt-auto grid grid-cols-2 gap-2 pt-6">
          <Button
            variant="secondary"
            size="lg"
            disabled={isPending}
            onClick={() => mutate({ mailId: invitation.mailId, answer: "declined" })}
          >
            {t("decline")}
          </Button>
          <Button
            size="lg"
            disabled={isPending}
            onClick={() => mutate({ mailId: invitation.mailId, answer: "accepted" })}
            className="font-semibold"
          >
            {t("accept")}
          </Button>
        </div>
      )}
    </>
  );
}
