import { createLoader, parseAsString, parseAsStringEnum } from "nuqs/server";
import type { Values } from "nuqs";
import { filtersSearchParams } from "@oba/shared/constants/search-params";
import {
  RUNBOOK_KEY_MAX_LENGTH,
  RUNBOOK_SORT_BYS,
  RunbookSortBy,
  type RunbookListParams,
} from "../schemas";

/*
 * The URL state of the runbook list. Kept out of the "use client" hook so
 * the page parses the same keys on the server and prefetches the list the
 * client then reads.
 */

/**
 * Search from the shared list keys; the server sends every runbook in one
 * answer, so there is no page or page size. The default order is by key,
 * oldest first, as the server's own. `key` narrows to one runbook by its
 * exact key, as a link from another page does, where `search` would also
 * match KRBK-10 for KRBK-1.
 */
export const runbookFilterParams = {
  search: filtersSearchParams.search,
  sortBy: parseAsStringEnum<RunbookSortBy>([...RUNBOOK_SORT_BYS]).withDefault(RunbookSortBy.key),
  sortDirection: parseAsStringEnum(["asc", "desc"] as const).withDefault("asc"),
  key: parseAsString,
};

export type RunbookFilterParams = Values<typeof runbookFilterParams>;

/** Parses the URL on the server, with the parsers the client hook uses. */
export const loadRunbookFilterParams = createLoader(runbookFilterParams);

/**
 * The list request of the URL state. The page and the hook both build it here,
 * so the prefetched list sits under the key the client reads. Empty filters
 * are left out rather than sent as null.
 */
export function toRunbookListParams(filters: RunbookFilterParams): RunbookListParams {
  const params: RunbookListParams = {
    sortBy: filters.sortBy,
    sortDirection: filters.sortDirection,
  };
  if (filters.search) params.search = filters.search;
  const key = filters.key?.trim().slice(0, RUNBOOK_KEY_MAX_LENGTH);
  if (key) params.key = key;
  return params;
}
