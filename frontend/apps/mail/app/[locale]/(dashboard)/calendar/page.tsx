import type { Metadata } from "next";
import { getTranslations } from "next-intl/server";
import { CalendarPage } from "@/features/calendar/components/calendar-page";

export async function generateMetadata(): Promise<Metadata> {
  const t = await getTranslations("menu");
  return { title: t("calendar") };
}

/**
 * Calendar
 *
 * One week of the user's events. Which week and which day an event falls on
 * depend on the viewer's time zone, which only the browser knows, so the
 * events load there and are not prefetched. The dashboard layout gates auth.
 */
export default function Page() {
  return <CalendarPage />;
}
