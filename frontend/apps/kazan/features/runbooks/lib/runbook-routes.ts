/** The route of the runbook list, for the sidebar and the links back to it. */
export const RUNBOOKS_PATH = "/runbooks";

/** The page of one runbook. */
export function runbookDetailHref(runbookId: string): string {
  return `${RUNBOOKS_PATH}/${encodeURIComponent(runbookId)}`;
}

/** The short link of a ticket, which opens it under its board. */
export function ticketKeyHref(ticketKey: string): string {
  return `/ticket/${encodeURIComponent(ticketKey)}`;
}
