import type { UserKind } from "@oba/shared/features/users/schema";
import { isAgent } from "@/lib/agent-member";

/** The fields of a saved ticket that name its runs page in Kaya. */
type RunsLinkTicket = {
  id: string;
  board?: { id: string } | null;
  assignees?: readonly { kind?: UserKind | null }[] | null;
};

/**
 * The Kaya page with the agent runs of a saved ticket, under `kayaOrigin`.
 * Null for a ticket without an agent assignee, which has no runs, and for one
 * without a board, since Kaya finds the ticket by its board and its id.
 */
export function kayaTicketRunsUrl(kayaOrigin: string, ticket: RunsLinkTicket): string | null {
  if (!ticket.board || !(ticket.assignees ?? []).some(isAgent)) return null;
  return `${kayaOrigin}/runs/boards/${ticket.board.id}/tickets/${ticket.id}`;
}
