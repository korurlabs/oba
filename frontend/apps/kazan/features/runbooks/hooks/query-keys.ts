import type { RunbookListParams } from "../schemas";

/*
 * Query keys of the runbook pages. Kept out of the "use client" hook files so
 * the pages can prefetch under the exact keys the hooks read; imported from a
 * client module, every export would become a client reference that the
 * server cannot call.
 */
export const RUNBOOK_KEYS = {
  all: ["runbooks"] as const,
  lists: () => [...RUNBOOK_KEYS.all, "list"] as const,
  list: (params: RunbookListParams) => [...RUNBOOK_KEYS.lists(), params] as const,
  detail: (runbookId: string) => [...RUNBOOK_KEYS.all, "detail", runbookId] as const,
};
