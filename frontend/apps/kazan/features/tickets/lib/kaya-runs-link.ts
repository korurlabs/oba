import type { UserKind } from "@oba/shared/features/users/schema";
import { isAgent } from "@/lib/agent-member";

/** The fields of a saved ticket that name its runs page in Kaya. */
type RunsLinkTicket = {
  id: string;
  board?: { id: string } | null;
  assignees?: readonly { kind?: UserKind | null }[] | null;
  /** True once an agent ran on the ticket, which keeps its runs reachable after the agent is unassigned. */
  hasAgentRuns?: boolean;
};

/**
 * The Kaya page with the agent runs of a saved ticket, under `kayaOrigin`.
 * Null for a ticket with neither an agent assignee nor earlier runs, which has
 * nothing to show there, and for one without a board, since Kaya finds the
 * ticket by its board and its id.
 */
export function kayaTicketRunsUrl(kayaOrigin: string, ticket: RunsLinkTicket): string | null {
  if (!ticket.board) return null;
  if (!ticket.hasAgentRuns && !(ticket.assignees ?? []).some(isAgent)) return null;
  return `${kayaOrigin}/runs/boards/${ticket.board.id}/tickets/${ticket.id}`;
}
