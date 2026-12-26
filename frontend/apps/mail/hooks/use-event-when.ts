"use client";

import { useTranslations } from "next-intl";
import { useDateFormat } from "@oba/shared/libs/i18n/use-date-format";
import type { EventTime } from "@/lib/event-time";

/** When an event is, in the viewer's time zone: its day or days, and its hours when they fit apart. */
export function useEventWhen(): (time: EventTime) => { days: string; hours: string | null } {
  const t = useTranslations("calendar");
  const { dayKey, formatDay, formatDateOnlyLong, formatTime } = useDateFormat();
  return (time) => {
    // A whole day is a calendar day, not an instant, so no zone may move it.
    if (time.isAllDay) {
      const { startDate, endDate } = time;
      const days =
        startDate === endDate
          ? formatDateOnlyLong(startDate)
          : t("daysRange", {
              startDay: formatDateOnlyLong(startDate),
              endDay: formatDateOnlyLong(endDate),
            });
      return { days, hours: t("allDay") };
    }
    const { startsAt, endsAt } = time;
    const times = { start: formatTime(startsAt), end: formatTime(endsAt) };
    if (dayKey(startsAt) === dayKey(endsAt)) {
      return { days: formatDay(startsAt), hours: t("time", times) };
    }
    const overDays = { startDay: formatDay(startsAt), endDay: formatDay(endsAt), ...times };
    return { days: t("timeOverDays", overDays), hours: null };
  };
}
