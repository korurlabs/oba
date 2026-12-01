/**
 * Query-key factory for the agent work of a ticket.
 *
 * Not marked "use client", so a server component can prefetch under the
 * exact key the client hook uses.
 *
 * The organization ID follows the prefix: the Axios client sends the
 * session's default organization as `X-Organization-ID`, so a switch of
 * organization must read other keys.
 */
export const AGENT_WORK_KEYS = {
  all: (orgId: string) => ["agent-work", orgId] as const,
  /** The runs, plans, pull request and review comments of one ticket. */
  detail: (orgId: string, boardId: string, ticketId: string) =>
    [...AGENT_WORK_KEYS.all(orgId), "detail", boardId, ticketId] as const,
};
