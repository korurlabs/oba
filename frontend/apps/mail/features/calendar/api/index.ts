import type { ApiResponse } from "@oba/shared/schema";
import { API_ROUTES } from "@/lib/api-routes";
import { api } from "@/lib/api/client";
import { withData } from "@/lib/api/envelope";
import { calendarEventSchema, type CalendarEvent } from "../schemas";

/**
 * The events of a week, given by its Monday. The answer has a day to spare on
 * both sides, because the viewer's week starts and ends at another moment than
 * the week in UTC. A declined invitation is left out.
 */
export async function listEvents(week: string): Promise<ApiResponse<CalendarEvent[]>> {
  const res = await api.get<ApiResponse<unknown>>(API_ROUTES.calendar.events, {
    params: { week },
  });
  return withData(calendarEventSchema.array(), res.data);
}
