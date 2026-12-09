import type { PlaybookListParams } from "../schemas";

/*
 * Query keys of the playbook pages. Kept out of the "use client" hook files so
 * the pages can prefetch under the exact keys the hooks read; imported from a
 * client module, every export would become a client reference that the
 * server cannot call.
 */
export const PLAYBOOK_KEYS = {
  all: ["playbooks"] as const,
  lists: () => [...PLAYBOOK_KEYS.all, "list"] as const,
  list: (params: PlaybookListParams) => [...PLAYBOOK_KEYS.lists(), params] as const,
  detail: (playbookId: string) => [...PLAYBOOK_KEYS.all, "detail", playbookId] as const,
};
