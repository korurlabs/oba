"use client";

import { useCallback } from "react";
import { useLocale, useTranslations } from "next-intl";
import type { DocumentPeriod } from "../lib/document-periods";

/** Names a period in the app's language: "This week", "Earlier in December", "November". */
export function usePeriodLabel() {
  const t = useTranslations("documents.periods");
  const locale = useLocale();

  return useCallback(
    (period: DocumentPeriod): string => {
      if (period.kind === "thisWeek") return t("thisWeek");
      const thisYear = period.month.slice(0, 4) === String(new Date().getFullYear());
      const month = new Intl.DateTimeFormat(locale, {
        month: "long",
        year: thisYear ? undefined : "numeric",
        // The month is a calendar month, not an instant, so no zone may shift it.
        timeZone: "UTC",
      }).format(new Date(`${period.month}-01T00:00:00Z`));
      if (period.kind === "thisMonth") return t("thisMonth", { month });
      return month.charAt(0).toLocaleUpperCase(locale) + month.slice(1);
    },
    [t, locale]
  );
}
