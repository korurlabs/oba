"use client";

import { useTranslations } from "next-intl";
import { Button } from "@oba/ui/sky/button";
import { MailAvatar } from "@/features/mail/components/mail-avatar";
import { useAnswerInvitation } from "@/features/mail/hooks/use-mail-changes";
import { useEventWhen } from "@/hooks/use-event-when";
import { MAIN_BUTTON, SIDE_BUTTON } from "@/lib/buttons";
import type { CalendarEvent } from "../schemas";

/** The picked event, and the answer to it while its invitation is still open. */
export function EventPanel({ event }: { event: CalendarEvent }) {
  const t = useTranslations("calendar");
  const { mutate, isPending, mustWait } = useAnswerInvitation();
  const { invitation } = event;
  const mailId = invitation?.mailId;
  const { days, hours } = useEventWhen()(event);
  const label = "text-muted-foreground mt-6 text-[13.5px] font-medium";

  return (
    <>
      <h2 className="text-[19px] leading-[1.35]">{event.title || t("noTitle")}</h2>
      <p className="text-muted-foreground mt-2 text-sm leading-[1.6]">
        {days}
        <br />
        {hours && (
          <>
            {hours}
            <br />
          </>
        )}
        {t(`places.${event.place}`)}
        {event.placeName && (
          <>
            <br />
            <span className="break-words">{event.placeName}</span>
          </>
        )}
      </p>
      {event.joinUrl && (
        <a
          href={event.joinUrl}
          target="_blank"
          rel="noopener noreferrer"
          className="text-link mt-2 max-w-full self-start text-sm break-words underline underline-offset-[3px]"
        >
          {t("joinOnline", { host: new URL(event.joinUrl).hostname })}
        </a>
      )}
      {event.people.length > 0 && (
        <>
          <h3 className={label}>{t("people")}</h3>
          <ul>
            {event.people.map((name, index) => (
              <li key={index} className="mt-[11px] flex items-center gap-[11px] text-sm">
                <MailAvatar name={name} className="size-[30px] rounded-[10px] text-[11px]" />
                <span className="min-w-0 break-words">{name}</span>
              </li>
            ))}
          </ul>
        </>
      )}
      {event.notes && (
        <>
          <h3 className={label}>{t("notes")}</h3>
          <p className="text-soft-foreground mt-2 text-sm leading-[1.6] break-words whitespace-pre-line">
            {event.notes}
          </p>
        </>
      )}
      {invitation?.answer === null && !invitation.mailId && (
        <p className="text-muted-foreground mt-6 text-sm leading-[1.6]">{t("answerInMail")}</p>
      )}
      {mailId && invitation?.answer === null && (
        <div className="mt-auto grid grid-cols-2 gap-2 pt-6">
          <Button
            variant="secondary"
            size="lg"
            disabled={isPending || mustWait}
            onClick={() => mutate({ mailId, answer: "declined" })}
            className={SIDE_BUTTON}
          >
            {t("decline")}
          </Button>
          <Button
            size="lg"
            disabled={isPending || mustWait}
            onClick={() => mutate({ mailId, answer: "accepted" })}
            className={MAIN_BUTTON}
          >
            {t("accept")}
          </Button>
        </div>
      )}
    </>
  );
}
