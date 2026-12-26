"use client";

import { useCallback } from "react";
import { useTranslations } from "next-intl";
import { useDateFormat } from "@oba/shared/i18n/use-date-format";

/** The text of a template's last change, "updated today" or "updated Nov 3, 2026", by the viewer's day. */
export function useTemplateChangedText() {
  const t = useTranslations("documentTemplates");
  const { formatDate, dayKey, relativeDay } = useDateFormat();

  return useCallback(
    (updatedAt: string): string => {
      const recent = relativeDay(dayKey(updatedAt));
      return recent ? t(`changed.${recent}`) : t("changed.on", { date: formatDate(updatedAt) });
    },
    [t, formatDate, dayKey, relativeDay]
  );
}
