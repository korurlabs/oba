import { useTranslations } from "next-intl";
import type { ReactNode } from "react";

import { ageText, exactDateTimeText } from "@/lib/format-time";

export type RelativeTimeProps = {
  /** The instant as the API sends it: ISO 8601 in UTC with `Z`. */
  value: string | null | undefined;
  /** The current time in milliseconds, from the page's `useNow`, so every age on a page moves together. */
  now: number;
  /** Shown when there is no time, such as "Never" or a dash; nothing by default. */
  fallback?: ReactNode;
  className?: string;
};

/**
 * How long ago something happened, as "5 min ago", with the exact date and
 * time in the viewer's zone on hover. A relative age reads fast in a list, but
 * a reader comparing two events or matching a log line needs the exact moment,
 * so it stays one hover away. The `time` element carries the instant for
 * assistive technology.
 */
export function RelativeTime({ value, now, fallback = null, className }: RelativeTimeProps) {
  const tTime = useTranslations("time");
  if (value === null || value === undefined || value === "") return <>{fallback}</>;
  return (
    <time dateTime={value} title={exactDateTimeText(tTime, value)} className={className}>
      {ageText(tTime, value, now)}
    </time>
  );
}
