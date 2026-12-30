import type { useTranslations } from "next-intl";

/** The translator of the `time` messages, the words of the texts below. */
export type TimeTranslator = ReturnType<typeof useTranslations<"time">>;

/** "just now", "5 min ago", "3 h ago" or "2 d ago"; "Never" when there is no time. */
export function ageText(t: TimeTranslator, iso: string | null | undefined, now: number): string {
  if (iso === null || iso === undefined) return t("never");
  const then = Date.parse(iso);
  if (Number.isNaN(then)) return iso;
  const seconds = Math.max(0, Math.round((now - then) / 1000));
  if (seconds < 60) return t("justNow");
  const minutes = Math.floor(seconds / 60);
  if (minutes < 60) return t("minutesAgo", { minutes });
  const hours = Math.floor(minutes / 60);
  if (hours < 24) return t("hoursAgo", { hours });
  return t("daysAgo", { days: String(Math.floor(hours / 24)) });
}

/** A date and time in the viewer's locale and time zone, as "23 Oct 2026, 14:30". */
export function dateTimeText(
  t: TimeTranslator,
  iso: string | null | undefined,
  timeZone?: string
): string {
  if (iso === null || iso === undefined) return t("never");
  const date = new Date(iso);
  if (Number.isNaN(date.getTime())) return iso;
  return new Intl.DateTimeFormat(undefined, {
    dateStyle: "medium",
    timeStyle: "short",
    timeZone,
  }).format(date);
}

/**
 * The exact moment in the viewer's locale and time zone, with seconds and the
 * zone named, as "23 Oct 2026, 14:30:05 GMT+3". A relative time shows it on
 * hover, so a reader can check when something happened to the second and in
 * which zone the clock reads.
 */
export function exactDateTimeText(
  t: TimeTranslator,
  iso: string | null | undefined,
  timeZone?: string
): string {
  if (iso === null || iso === undefined) return t("never");
  const date = new Date(iso);
  if (Number.isNaN(date.getTime())) return iso;
  return new Intl.DateTimeFormat(undefined, {
    dateStyle: "medium",
    timeStyle: "long",
    timeZone,
  }).format(date);
}

/** The next moment a daily `HH:mm` in UTC is due; exactly at that time still counts, as on the server. */
export function nextTimeOfDayUtc(time: string, now: number): Date {
  const next = new Date(`${new Date(now).toISOString().slice(0, 10)}T${time}:00Z`);
  if (next.getTime() < now) next.setUTCDate(next.getUTCDate() + 1);
  return next;
}

/** The short name of the time zone at that moment, as "GMT+3" or "UTC"; daylight saving changes it. */
export function zoneName(date: Date, timeZone?: string): string {
  const format = new Intl.DateTimeFormat("en", { timeZone, timeZoneName: "short" });
  return format.formatToParts(date).find((part) => part.type === "timeZoneName")?.value ?? "";
}
