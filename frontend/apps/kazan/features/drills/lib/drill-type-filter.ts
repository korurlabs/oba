import { parseAsStringLiteral } from "nuqs";
import { TicketDrillTypeSchema, type TicketDrillType } from "@/features/tickets/schemas";

/** Search-param key of the drill register's type filter. */
export const DRILL_TYPE_PARAM = "drillType";

/** The drill type in the URL; an unknown value reads as no filter. */
export const drillTypeParser = parseAsStringLiteral(TicketDrillTypeSchema.options);

/**
 * The drills of one type. The server's cross-board list sends every drill in
 * one answer and filters by ticket type only, so the register narrows it by
 * drill type here. No type keeps every drill.
 */
export function filterByDrillType<T extends { drillType?: TicketDrillType | null }>(
  tickets: readonly T[],
  drillType: TicketDrillType | null
): T[] {
  if (!drillType) return [...tickets];
  return tickets.filter((ticket) => ticket.drillType === drillType);
}
