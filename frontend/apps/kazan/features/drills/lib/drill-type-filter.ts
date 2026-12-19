import type { TicketDrillType } from "@/features/tickets/schemas";

/**
 * The drills of the chosen types. The server's cross-board list sends every
 * drill in one answer and filters by ticket type only, so the register
 * narrows it by drill type here. No type chosen keeps every drill.
 */
export function filterByDrillType<T extends { drillType?: TicketDrillType | null }>(
  tickets: readonly T[],
  drillTypes: readonly TicketDrillType[] | null | undefined
): T[] {
  if (!drillTypes || drillTypes.length === 0) return [...tickets];
  return tickets.filter((ticket) => !!ticket.drillType && drillTypes.includes(ticket.drillType));
}
