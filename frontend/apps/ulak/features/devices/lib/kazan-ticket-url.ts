/**
 * The ticket's page in Kazan, under `kazanOrigin`. Kazan finds a ticket by its
 * key, which is encoded so it stays one path segment.
 */
export function kazanTicketUrl(kazanOrigin: string, ticketKey: string): string {
  return `${kazanOrigin}/ticket/${encodeURIComponent(ticketKey)}`;
}
