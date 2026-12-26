"use client";

import { useLocale, useTranslations } from "next-intl";
import { formatDateOnly, formatDateOnlyRange } from "@oba/shared/lib/date-only";
import { useDateFormat } from "@oba/shared/libs/i18n/use-date-format";
import { Button } from "@oba/ui/sky/button";
import { MailAvatar } from "@/features/mail/components/mail-avatar";
import { canAnswerInvitation } from "@/features/mail/api";
import { useAnswerInvitation } from "@/features/mail/hooks/use-mail-changes";
import type { CalendarEvent } from "../schemas";

/** When an event is, in one line or two. */
function EventWhen({ event }: { event: CalendarEvent }) {
  const t = useTranslations("calendar");
  const locale = useLocale();
  const { dayKey, formatDay, formatTime } = useDateFormat();

  if (event.isAllDay) {
    const { startDate, endDate } = event;
    return (
      <>
        {startDate === endDate
          ? formatDateOnly(startDate, locale)
          : formatDateOnlyRange(startDate, endDate, locale)}
        <br />
        {t("allDay")}
      </>
    );
  }
  const [startDay, endDay] = [formatDay(event.startsAt), formatDay(event.endsAt)];
  const times = { start: formatTime(event.startsAt), end: formatTime(event.endsAt) };
  if (dayKey(event.startsAt) !== dayKey(event.endsAt)) {
    return t("timeOverDays", { startDay, endDay, ...times });
  }
  return (
    <>
      {startDay}
      <br />
      {t("time", times)}
    </>
  );
}

/** The picked event, and the answer to it while its invitation is still open. */
export function EventPanel({ event }: { event: CalendarEvent }) {
  const t = useTranslations("calendar");
  const { mutate, isPending } = useAnswerInvitation();
  const { invitation } = event;
  const mailId = invitation?.mailId && canAnswerInvitation(invitation.mailId) && invitation.mailId;
  const label = "text-muted-foreground mt-6 text-[13.5px] font-medium";

  return (
    <>
      <h2 className="text-[19px] leading-[1.35]">{event.title || t("noTitle")}</h2>
      <p className="text-muted-foreground mt-2 text-sm leading-[1.6]">
        <EventWhen event={event} />
        <br />
        {t(`places.${event.place}`)}
      </p>
      {event.people.length > 0 && (
        <>
          <h3 className={label}>{t("people")}</h3>
          <ul>
            {event.people.map((name, index) => (
              <li key={index} className="mt-2.5 flex items-center gap-3 text-sm">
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
          <p className="mt-2 text-sm leading-[1.6] break-words whitespace-pre-line">
            {event.notes}
          </p>
        </>
      )}
      {invitation?.answer === null && !mailId && (
        <p className="text-muted-foreground mt-6 text-sm leading-[1.6]">{t("answerInMail")}</p>
      )}
      {mailId && invitation?.answer === null && (
        <div className="mt-auto grid grid-cols-2 gap-2 pt-6">
          <Button
            variant="secondary"
            size="lg"
            disabled={isPending}
            onClick={() => mutate({ mailId, answer: "declined" })}
          >
            {t("decline")}
          </Button>
          <Button
            size="lg"
            disabled={isPending}
            onClick={() => mutate({ mailId, answer: "accepted" })}
            className="font-semibold"
          >
            {t("accept")}
          </Button>
        </div>
      )}
    </>
  );
}
