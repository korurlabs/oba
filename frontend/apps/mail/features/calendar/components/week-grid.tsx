"use client";

import { useLocale, useTranslations } from "next-intl";
import { formatDateOnlyWeekday } from "@oba/shared/lib/date-only";
import { useDateFormat } from "@oba/shared/libs/i18n/use-date-format";
import { cn } from "@/lib/utils";
import { daysOfEvent, isOnDay, placeEvents, SHORTEST_EVENT } from "../lib/week";
import type { CalendarEvent } from "../schemas";

const HOUR_HEIGHT = 71;

export type WeekGridProps = {
  days: readonly string[];
  today: string;
  events: readonly CalendarEvent[];
  pickedId: string | null;
  onPick: (eventId: string) => void;
};

/**
 * The days beside each other with the events at their time. It shows the
 * working day, and more hours when an event is earlier or later than that.
 * What takes the whole day stands above the hours.
 */
export function WeekGrid({ days, today, events, pickedId, onPick }: WeekGridProps) {
  const t = useTranslations("calendar");
  const locale = useLocale();
  const clock = useDateFormat();

  const placedOf = new Map(days.map((day) => [day, placeEvents(events, day, clock)]));
  const placed = [...placedOf.values()].flat();
  const allDay = events.filter((event) => event.isAllDay);
  const first = Math.floor(Math.min(8, ...placed.map(({ start }) => start)));
  const last = Math.ceil(Math.max(18, ...placed.map(({ end }) => end)));
  const hours = Array.from({ length: last - first }, (_, index) => first + index);
  const columns = { gridTemplateColumns: `58px repeat(${days.length}, minmax(0, 1fr))` };
  const isOpen = (event: CalendarEvent) => event.invitation?.answer === null;
  const boxOf = (event: CalendarEvent) =>
    cn(
      "flex flex-col gap-0.5 overflow-hidden rounded-[12px] border-2 px-2.5 py-2 text-left",
      isOpen(event) ? "border-separator bg-card" : "bg-selected border-transparent",
      event.id === pickedId && "border-primary"
    );

  return (
    <div className="min-h-0 flex-1 overflow-auto">
      <div className="min-w-[660px]">
        <div
          className="bg-card border-separator sticky top-0 z-10 grid h-[38px] items-center border-b"
          style={columns}
        >
          <span />
          {days.map((day) => (
            <h2
              key={day}
              aria-current={day === today ? "date" : undefined}
              className={cn(
                "pl-2 font-sans text-[13.5px]",
                day === today ? "text-link" : "text-soft-foreground font-normal"
              )}
            >
              {formatDateOnlyWeekday(day, locale)}
            </h2>
          ))}
        </div>
        {allDay.length > 0 && (
          <div className="border-separator grid border-b" style={columns}>
            <span className="text-muted-foreground py-2 pr-2.5 text-right text-xs">
              {t("allDay")}
            </span>
            {days.map((day) => (
              <div
                key={day}
                className={cn(
                  "border-separator flex flex-col gap-1 border-l py-1 pr-1.5 pl-[5px]",
                  day === today && "bg-summary"
                )}
              >
                {allDay
                  .filter((event) => isOnDay(daysOfEvent(event, clock), day))
                  .map((event) => (
                    <button
                      key={event.id}
                      type="button"
                      aria-pressed={event.id === pickedId}
                      onClick={() => onPick(event.id)}
                      className={boxOf(event)}
                    >
                      <span className="text-[13px] leading-[1.3] font-medium break-words">
                        {event.title || t("noTitle")}
                      </span>
                      {isOpen(event) && <span className="text-xs">{t("notAnswered")}</span>}
                    </button>
                  ))}
              </div>
            ))}
          </div>
        )}
        <div className="grid" style={{ ...columns, height: hours.length * HOUR_HEIGHT }}>
          <div aria-hidden className="relative">
            {hours.map((hour, index) => (
              <span
                key={hour}
                className="text-muted-foreground absolute right-2.5 text-xs"
                style={{ top: index * HOUR_HEIGHT + 4 }}
              >
                {`${String(hour).padStart(2, "0")}:00`}
              </span>
            ))}
          </div>
          {days.map((day) => (
            <div
              key={day}
              className={cn("border-separator relative border-l", day === today && "bg-summary")}
            >
              {hours.slice(1).map((hour, index) => (
                <span
                  key={hour}
                  aria-hidden
                  className="border-separator absolute inset-x-0 border-t border-dashed"
                  style={{ top: (index + 1) * HOUR_HEIGHT }}
                />
              ))}
              {placedOf.get(day)?.map(({ event, start, end, lane, laneCount }) => (
                <button
                  key={event.id}
                  type="button"
                  aria-pressed={event.id === pickedId}
                  onClick={() => onPick(event.id)}
                  className={cn("absolute", boxOf(event))}
                  style={{
                    top: (start - first) * HOUR_HEIGHT + 2,
                    height: Math.max(end - start, SHORTEST_EVENT) * HOUR_HEIGHT - 4,
                    left: `calc(5px + (100% - 11px) * ${lane / laneCount})`,
                    width: `calc((100% - 11px) / ${laneCount})`,
                  }}
                >
                  <span className="text-[13px] leading-[1.3] font-medium">
                    {event.title || t("noTitle")}
                  </span>
                  <span className="text-xs">
                    {isOpen(event)
                      ? t("notAnswered")
                      : t("time", {
                          start: clock.formatTime(event.startsAt),
                          end: clock.formatTime(event.endsAt),
                        })}
                  </span>
                </button>
              ))}
            </div>
          ))}
        </div>
      </div>
    </div>
  );
}
