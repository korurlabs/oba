"use client";

import { useQuery } from "@tanstack/react-query";
import { useOrganizationId } from "@oba/shared/features/organizations/hooks/use-organization-id";
import { listEvents } from "../api";
import { weekPeriod } from "../lib/week";
import { CALENDAR_KEYS } from "./query-keys";

/** The events of the week that starts on this Monday; waits for the organization. */
export function useEvents(week: string) {
  const organizationId = useOrganizationId();
  return useQuery({
    queryKey: CALENDAR_KEYS.week(organizationId ?? "", week),
    queryFn: () => listEvents(weekPeriod(week)),
    enabled: !!organizationId,
  });
}
