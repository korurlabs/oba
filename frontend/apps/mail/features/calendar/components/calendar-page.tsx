"use client";

import { useDateFormat } from "@oba/shared/libs/i18n/use-date-format";
import { useNow } from "next-intl";
import { CalendarView } from "./calendar-view";

/** The calendar on the viewer's own day, which moves on when the page stays open past midnight. */
export function CalendarPage() {
  const { dayKey } = useDateFormat();
  return <CalendarView today={dayKey(useNow({ updateInterval: 60_000 }))} />;
}
