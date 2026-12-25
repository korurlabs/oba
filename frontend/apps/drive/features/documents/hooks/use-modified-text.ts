"use client";

import { useCallback } from "react";
import { useTranslations } from "next-intl";
import { useDateFormat } from "@oba/shared/i18n/use-date-format";

/**
 * The short text of when a row last changed, in the viewer's zone, as a file
 * library shows it: "Today 14:32" or "Yesterday 09:10" for a recent change,
 * "Dec 3" for a day of the current year, and "Dec 3, 2025" for an older one.
 * The year is read from the viewer's calendar day, so a change late on New
 * Year's Eve counts in the year the viewer saw it.
 */
export function useModifiedText() {
  const t = useTranslations("documents");
  const { formatDate, formatTime, dayKey, relativeDay } = useDateFormat();

  return useCallback(
    (updatedAt: string): string => {
      const day = dayKey(updatedAt);
      const recent = relativeDay(day);
      if (recent) return t(`modified.${recent}`, { time: formatTime(updatedAt) });
      const thisYear = day.slice(0, 4) === dayKey(new Date()).slice(0, 4);
      return formatDate(updatedAt, thisYear ? "monthDay" : "date");
    },
    [t, formatDate, formatTime, dayKey, relativeDay]
  );
}
