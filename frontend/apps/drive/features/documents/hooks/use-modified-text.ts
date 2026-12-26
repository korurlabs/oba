"use client";

import { useCallback } from "react";
import { useDateFormat } from "@oba/shared/i18n/use-date-format";

/**
 * The short text of when a row last changed, in the viewer's zone: the day and
 * the time ("Dec 18 14:22") within the current year, and the date alone
 * ("Dec 3, 2025") before it. The year is read from the viewer's calendar day,
 * so a change late on New Year's Eve counts in the year the viewer saw it.
 */
export function useModifiedText() {
  const { formatDate, formatTime, dayKey } = useDateFormat();

  return useCallback(
    (updatedAt: string): string => {
      const thisYear = dayKey(updatedAt).slice(0, 4) === dayKey(new Date()).slice(0, 4);
      return thisYear
        ? `${formatDate(updatedAt, "monthDay")} ${formatTime(updatedAt)}`
        : formatDate(updatedAt, "date");
    },
    [formatDate, formatTime, dayKey]
  );
}
