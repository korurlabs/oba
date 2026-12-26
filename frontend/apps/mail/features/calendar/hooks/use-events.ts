"use client";

import { useQuery } from "@tanstack/react-query";
import { useMailOwner } from "@/features/mail/hooks/use-mail-owner";
import { listEvents } from "../api";
import { weekPeriod } from "../lib/week";
import { CALENDAR_KEYS } from "./query-keys";

/** The events of the week that starts on this Monday; waits for the organization. */
export function useEvents(week: string) {
  const owner = useMailOwner();
  return useQuery({
    queryKey: CALENDAR_KEYS.week(owner ?? "", week),
    queryFn: () => listEvents(weekPeriod(week)),
    enabled: !!owner,
  });
}
