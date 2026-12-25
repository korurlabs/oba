import type { ApiResponse } from "@oba/shared/schema";
import { API_ROUTES } from "@/lib/api-routes";
import { api } from "@/lib/api/client";
import { withData } from "@/lib/api/envelope";
import type { WeekPeriod } from "../lib/week";
import { calendarEventSchema, type CalendarEvent } from "../schemas";

/** The events that overlap a week of the viewer. A declined invitation is left out. */
export async function listEvents(period: WeekPeriod): Promise<ApiResponse<CalendarEvent[]>> {
  const res = await api.get<ApiResponse<unknown>>(API_ROUTES.calendar.events, {
    params: period,
  });
  return withData(calendarEventSchema.array(), res.data);
}
