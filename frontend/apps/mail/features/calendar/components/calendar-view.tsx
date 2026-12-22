"use client";

import { ChevronLeft, ChevronRight } from "lucide-react";
import { useFormatter, useTranslations } from "next-intl";
import { useQueryStates } from "nuqs";
import { addDaysToDateOnly } from "@oba/shared/lib/date-only";
import { useDateFormat } from "@oba/shared/libs/i18n/use-date-format";
import { Button } from "@oba/ui/sky/button";
import { LoadError, TableLoading } from "@oba/ui/sky/page-states";
import { calendarParams } from "../hooks/calendar-params";
import { useEvents } from "../hooks/use-events";
import { daysOfWeek, mondayOf, weekNumberOf } from "../lib/week";
import { EventPanel } from "./event-panel";
import { WeekGrid } from "./week-grid";

/**
 * One week of the user's calendar with the picked event beside it. Until the
 * user picks one, that is the first event of today, or else of the week.
 */
export function CalendarView({ today }: { today: string }) {
  const t = useTranslations("calendar");
  const format = useFormatter();
  const { dayKey } = useDateFormat();
  const [{ week, event: pickedId }, setParams] = useQueryStates(calendarParams);
  const monday = week ?? mondayOf(today);
  const { data, isError, refetch } = useEvents(monday);

  const days = daysOfWeek(
    monday,
    (data?.data ?? []).map((event) => dayKey(event.startsAt))
  );
  const events = (data?.data ?? []).filter((event) => days.includes(dayKey(event.startsAt)));
  const picked =
    events.find((event) => event.id === pickedId) ??
    events.find((event) => dayKey(event.startsAt) === today) ??
    events[0];
  const showWeek = (next: string | null) => void setParams({ week: next, event: null });

  return (
    <div className="flex min-h-0 flex-1 gap-3 p-3 pl-0 max-lg:flex-col max-lg:overflow-auto max-md:pl-3">
      <section
        aria-labelledby="calendar-title"
        className="bg-card flex min-h-0 min-w-0 flex-1 flex-col overflow-hidden rounded-[20px] max-lg:flex-none"
      >
        <div className="flex min-h-16 shrink-0 flex-wrap items-center gap-1 px-5 py-2">
          <h1 id="calendar-title" className="min-w-0 flex-1 text-xl">
            {format.dateTimeRange(new Date(monday), new Date(addDaysToDateOnly(monday, 4)), {
              day: "numeric",
              month: "long",
              year: "numeric",
              timeZone: "UTC",
            })}
          </h1>
          <span className="text-muted-foreground mr-2 text-[13.5px]">
            {t("week", { number: weekNumberOf(monday) })}
          </span>
          <Button variant="ghost" onClick={() => showWeek(null)}>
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
            {isError ? (
              <LoadError
                title={t("loadError")}
                message={t("loadErrorHint")}
                retryLabel={t("retry")}
                onRetry={() => void refetch()}
              />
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
