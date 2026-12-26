"use client";

import { useTimeZone, useTranslations } from "next-intl";
import { localDayRange } from "@oba/shared/lib/date-only";
import { useDateFormat } from "@oba/shared/libs/i18n/use-date-format";
import type { EventTime } from "@/lib/event-time";

/** When an event is, in the viewer's time zone: its day or days, and its hours when they fit apart. */
export function useEventWhen(): (time: EventTime) => { days: string; hours: string | null } {
  const t = useTranslations("calendar");
  const timeZone = useTimeZone();
  const { dayKey, formatDay, formatTime } = useDateFormat();

  /**
   * A whole day in the same words as a day with hours. The day is shown from
   * its first moment in the zone it is formatted in, so no zone can move it to
   * the day before or after.
   */
  const formatWholeDay = (day: string): string => {
    const range = localDayRange(day, day, timeZone);
    if (range) return formatDay(range.from);
    console.warn("[useEventWhen] whole day is not a YYYY-MM-DD day", day);
    return day;
  };

  return (time) => {
    if (time.isAllDay) {
      const { startDate, endDate } = time;
      const days =
        startDate === endDate
          ? formatWholeDay(startDate)
          : t("daysRange", {
              startDay: formatWholeDay(startDate),
              endDay: formatWholeDay(endDate),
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
