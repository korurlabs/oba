/** The route of the playbook list, for the sidebar and the links back to it. */
export const PLAYBOOKS_PATH = "/playbooks";

/** The page of one playbook. */
export function playbookDetailHref(playbookId: string): string {
  return `${PLAYBOOKS_PATH}/${encodeURIComponent(playbookId)}`;
}

/** The playbook list narrowed to one key, for a link that knows only the key. */
export function playbookKeyHref(playbookKey: string): string {
  return `${PLAYBOOKS_PATH}?key=${encodeURIComponent(playbookKey)}`;
}
