"use client";

import { ChevronLeft, ChevronRight } from "lucide-react";
import { useLocale, useTranslations } from "next-intl";
import { useQueryStates } from "nuqs";
import {
  addDaysToDateOnly,
  formatDateOnlyRange,
  isoWeekOfDateOnly,
  mondayOfDateOnly,
} from "@oba/shared/lib/date-only";
import { useDateFormat } from "@oba/shared/libs/i18n/use-date-format";
import { Button } from "@oba/ui/sky/button";
import { TableLoading } from "@oba/ui/sky/page-states";
import { MailLoadError, MailRefreshError } from "@/features/mail/components/mail-load-error";
import { HEAD_BUTTON } from "@/lib/buttons";
import { calendarParams } from "../hooks/calendar-params";
import { useEvents } from "../hooks/use-events";
import { daysOfEvent, daysOfWeek, isOnDay } from "../lib/week";
import type { CalendarEvent } from "../schemas";
import { EventPanel } from "./event-panel";
import { WeekGrid } from "./week-grid";

/**
 * One week of the user's calendar with the picked event beside it. Until the
 * user picks one, that is the first event of today, or else of the week.
 */
export function CalendarView({ today }: { today: string }) {
  const t = useTranslations("calendar");
  const locale = useLocale();
  const clock = useDateFormat();
  const [{ week, event: pickedId }, setParams] = useQueryStates(calendarParams);
  const monday = week ?? mondayOfDateOnly(today);
  const { data, error, refetch } = useEvents(monday);

  const answered = data?.data ?? [];
  const days = daysOfWeek(
    monday,
    answered.map((event) => daysOfEvent(event, clock))
  );
  const isOn = (event: CalendarEvent, day: string) => isOnDay(daysOfEvent(event, clock), day);
  const events = answered.filter((event) => days.some((day) => isOn(event, day)));
  const picked =
    events.find((event) => event.id === pickedId) ??
    events.find((event) => isOn(event, today)) ??
    events[0];
  const showWeek = (next: string | null) => void setParams({ week: next, event: null });

  return (
    <div className="flex min-h-0 flex-1 gap-3 pr-4 pb-4 max-lg:flex-col max-lg:overflow-auto max-md:px-3 max-md:pb-3">
      <section
        aria-labelledby="calendar-title"
        className="bg-card flex min-h-0 min-w-0 flex-1 flex-col overflow-hidden rounded-[20px] max-lg:flex-none"
      >
        <div className="flex min-h-16 shrink-0 flex-wrap items-center gap-1 px-5 py-2">
          {/* On a phone the days take a line of their own, as a long month has no room beside the rest. */}
          <h1 id="calendar-title" className="flex-1 text-xl max-sm:basis-full">
            {formatDateOnlyRange(monday, days[days.length - 1] ?? monday, locale)}
          </h1>
          <span className="text-muted-foreground mr-2 text-[13.5px]">
            {t("week", { number: isoWeekOfDateOnly(monday) ?? "" })}
          </span>
          <Button variant="ghost" onClick={() => showWeek(null)} className={HEAD_BUTTON}>
            {t("today")}
          </Button>
          <Button
            variant="ghost"
            size="icon"
            aria-label={t("previous")}
            onClick={() => showWeek(addDaysToDateOnly(monday, -7))}
          >
            <ChevronLeft aria-hidden />
          </Button>
          <Button
            variant="ghost"
            size="icon"
            aria-label={t("next")}
            onClick={() => showWeek(addDaysToDateOnly(monday, 7))}
          >
            <ChevronRight aria-hidden />
          </Button>
        </div>
        {data && error && (
          <div className="px-2">
            <MailRefreshError error={error} onRetry={() => void refetch()} />
          </div>
        )}
        {data ? (
          <WeekGrid
            days={days}
            today={today}
            events={events}
            pickedId={picked?.id ?? null}
            onPick={(eventId) => void setParams({ event: eventId })}
          />
        ) : (
          <div className="p-5">
            {error ? (
              <MailLoadError error={error} onRetry={() => void refetch()} />
            ) : (
              <TableLoading label={t("loading")} />
            )}
          </div>
        )}
      </section>
      <aside
        aria-label={t("event")}
        className="bg-card flex shrink-0 flex-col overflow-auto rounded-[20px] p-6 lg:w-72"
      >
        {picked ? (
          <EventPanel key={picked.id} event={picked} />
        ) : (
          <p className="text-muted-foreground m-auto text-center text-sm">
            {data ? t("empty") : null}
          </p>
        )}
      </aside>
    </div>
  );
}
