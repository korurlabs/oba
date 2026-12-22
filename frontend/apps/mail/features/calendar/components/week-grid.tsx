"use client";

import { useFormatter, useTranslations } from "next-intl";
import { useDateFormat } from "@oba/shared/libs/i18n/use-date-format";
import { cn } from "@/lib/utils";
import { hoursOf } from "../lib/week";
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
 */
export function WeekGrid({ days, today, events, pickedId, onPick }: WeekGridProps) {
  const t = useTranslations("calendar");
  const format = useFormatter();
  const { dayKey, formatTime } = useDateFormat();

  const placed = events.map((event) => {
    const day = dayKey(event.startsAt);
    const start = hoursOf(formatTime(event.startsAt));
    // An event that runs past midnight is drawn to the end of its first day.
    const end = dayKey(event.endsAt) === day ? hoursOf(formatTime(event.endsAt)) : 24;
    return { event, day, start, end };
  });
  const first = Math.floor(Math.min(8, ...placed.map(({ start }) => start)));
  const last = Math.ceil(Math.max(18, ...placed.map(({ end }) => end)));
  const hours = Array.from({ length: last - first }, (_, index) => first + index);
  const columns = { gridTemplateColumns: `58px repeat(${days.length}, minmax(0, 1fr))` };

  return (
    <div className="min-h-0 flex-1 overflow-auto">
      <div className="min-w-[660px]">
        <div
          className="bg-card sticky top-0 z-10 grid h-[38px] items-center border-b"
          style={columns}
        >
          <span />
          {days.map((day) => (
            <h2
              key={day}
              aria-current={day === today ? "date" : undefined}
              className={cn(
                "pl-2 font-sans text-[13.5px]",
                day === today ? "text-link" : "text-muted-foreground font-normal"
              )}
            >
              {format.dateTime(new Date(day), {
                weekday: "short",
                day: "numeric",
                timeZone: "UTC",
              })}
            </h2>
          ))}
        </div>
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
            <div key={day} className={cn("relative border-l", day === today && "bg-summary")}>
              {hours.slice(1).map((hour, index) => (
                <span
                  key={hour}
                  aria-hidden
                  className="absolute inset-x-0 border-t border-dashed"
                  style={{ top: (index + 1) * HOUR_HEIGHT }}
                />
              ))}
              {placed
                .filter((item) => item.day === day)
                .map(({ event, start, end }) => {
                  const isOpen = event.invitation?.answer === null;
                  return (
                    <button
                      key={event.id}
                      type="button"
                      aria-pressed={event.id === pickedId}
                      onClick={() => onPick(event.id)}
                      className={cn(
                        "absolute right-1.5 left-[5px] flex flex-col gap-0.5 overflow-hidden rounded-xl border-2 px-2.5 py-1.5 text-left",
                        isOpen ? "bg-card" : "bg-selected border-transparent",
                        event.id === pickedId && "border-primary"
                      )}
                      style={{
                        top: (start - first) * HOUR_HEIGHT + 2,
                        height: Math.max((end - start) * HOUR_HEIGHT - 4, 24),
                      }}
                    >
                      <span className="text-[13px] leading-[1.3] font-medium">{event.title}</span>
                      <span className="text-xs">
                        {isOpen
                          ? t("notAnswered")
                          : t("time", {
                              start: formatTime(event.startsAt),
                              end: formatTime(event.endsAt),
                            })}
                      </span>
                    </button>
                  );
                })}
            </div>
          ))}
        </div>
      </div>
    </div>
  );
}
