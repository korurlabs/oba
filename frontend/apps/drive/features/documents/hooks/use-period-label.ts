"use client";

import { useCallback } from "react";
import { useLocale, useTranslations } from "next-intl";
import { useDateFormat } from "@oba/shared/i18n/use-date-format";
import { documentPeriod } from "../lib/document-periods";

/**
 * Names the period of a change in the app's language and the viewer's zone:
 * "This week", "Earlier in December", "November", "November 2025".
 */
export function usePeriodLabel() {
  const t = useTranslations("documents.periods");
  const locale = useLocale();
  const { dayKey, formatDate } = useDateFormat();

  return useCallback(
    (updatedAt: string): string => {
      const period = documentPeriod(dayKey(updatedAt), dayKey(new Date()));
      if (period === "thisWeek") return t("thisWeek");
      if (period === "thisMonth") return t("thisMonth", { month: formatDate(updatedAt, "month") });
      const month = formatDate(updatedAt, period === "thisYear" ? "month" : "monthYear");
      return month.charAt(0).toLocaleUpperCase(locale) + month.slice(1);
    },
    [t, locale, dayKey, formatDate]
  );
}
