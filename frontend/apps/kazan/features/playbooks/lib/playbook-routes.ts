/** The route of the playbook list, for the sidebar and the links back to it. */
export const PLAYBOOKS_PATH = "/playbooks";

/** The page of one playbook. */
export function playbookDetailHref(playbookId: string): string {
  return `${PLAYBOOKS_PATH}/${encodeURIComponent(playbookId)}`;
}

/** The short link of a ticket, which opens it under its board. */
export function ticketKeyHref(ticketKey: string): string {
  return `/ticket/${encodeURIComponent(ticketKey)}`;
}
