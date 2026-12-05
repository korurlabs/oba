/**
 * Server lookups of the ticket pages, `/ticket/<KEY>` and
 * `/board/<slug>/ticket/<KEY>`. A colocated module, not a route.
 *
 * Both lookups read "no such ticket" as null, which the pages turn into the
 * not-found screen: the key filter of the ticket list answers an empty list,
 * and the id lookup a 404, alike for a ticket that does not exist and for one
 * on a board the user is not a member of, so the page never reveals which it
 * was. Every other failure is re-thrown, so the error boundary shows it
 * instead of a misleading not-found screen.
 */

import { isApiError } from "@oba/shared/api/axios";
import { getTicketByKey } from "@/features/all-tickets/api";
import { getTicketById } from "@/features/tickets/api";
import type { TicketBoardResponse } from "@/features/tickets/schemas";

/** What a ticket page needs to place a ticket: its ids, its key and its board. */
export interface TicketPageTicket {
  id: string;
  key: string;
  board: TicketBoardResponse;
}

/** The ticket with this key, or null when the user has no such ticket. */
export function findTicketByKey(ticketKey: string): Promise<TicketPageTicket | null> {
  return findTicket(() => getTicketByKey(ticketKey));
}

type PageTicketSource = { id: string; key: string; board?: TicketBoardResponse | null };

/**
 * The ticket with this id on this board, or null when there is none. Only
 * links made before tickets were addressed by key carry an id.
 */
export function findTicketById(boardId: string, ticketId: string): Promise<TicketPageTicket | null> {
  return findTicket(async () => (await getTicketById(boardId, ticketId)).data);
}

async function findTicket(
  load: () => Promise<PageTicketSource | null | undefined>,
): Promise<TicketPageTicket | null> {
  try {
    const ticket = await load();
    // A ticket page lives under its board, so a ticket without one has no page.
    if (!ticket?.board) return null;
    return { id: ticket.id, key: ticket.key, board: ticket.board };
  } catch (error) {
    if (isApiError(error) && error.status === 404) return null;
    throw error;
  }
}
