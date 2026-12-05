"use client";

import { useEffect, useState } from "react";
import { useLocale } from "next-intl";
import { useDateFormat } from "@oba/shared/i18n/use-date-format";
import { formatRelativeTime } from "../lib/relative-time";

/** How often the relative times move on while the page stays open. */
const TICK_MS = 60_000;

/** The current time, moved on once a minute. */
function useNow(): Date {
  const [now, setNow] = useState(() => new Date());
  useEffect(() => {
    const timer = setInterval(() => setNow(new Date()), TICK_MS);
    return () => clearInterval(timer);
  }, []);
  return now;
}

interface BackupTimeProps {
  value: string | null;
  /** What shows when there is no time yet; a dash by default. */
  emptyLabel?: string;
}

/**
 * An instant as "3 hours ago", with the exact time on hover. The server
 * renders it with its own clock and the browser with the viewer's, so the
 * text may differ by a minute; React keeps the browser's.
 */
export function BackupTime({ value, emptyLabel = "—" }: BackupTimeProps) {
  const locale = useLocale();
  const dates = useDateFormat();
  const now = useNow();

  if (!value) return <span className="text-muted-foreground text-xs">{emptyLabel}</span>;
  return (
    <time
      dateTime={value}
      title={dates.formatDateTime(value)}
      suppressHydrationWarning
      className="text-muted-foreground text-xs whitespace-nowrap"
    >
      {formatRelativeTime(value, now, locale)}
    </time>
  );
}
