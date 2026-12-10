import type { useTranslations } from "next-intl";

/** The translator of the `time` messages, the words of {@link ageText} and {@link dateTimeText}. */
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
