import { createLoader, parseAsString, parseAsStringEnum } from "nuqs/server";
import type { Values } from "nuqs";
import { filtersSearchParams } from "@oba/shared/constants/search-params";
import {
  PLAYBOOK_KEY_MAX_LENGTH,
  PLAYBOOK_SORT_BYS,
  PlaybookSortBy,
  type PlaybookListParams,
} from "../schemas";

/*
 * The URL state of the playbook list. Kept out of the "use client" hook so
 * the page parses the same keys on the server and prefetches the list the
 * client then reads.
 */

/**
 * Search from the shared list keys; the server sends every playbook in one
 * answer, so there is no page or page size. The default order is by key,
 * oldest first, as the server's own. `key` narrows to one playbook by its
 * exact key, as a link from another page does, where `search` would also
 * match KPBK-10 for KPBK-1.
 */
export const playbookFilterParams = {
  search: filtersSearchParams.search,
  sortBy: parseAsStringEnum<PlaybookSortBy>([...PLAYBOOK_SORT_BYS]).withDefault(PlaybookSortBy.key),
  sortDirection: parseAsStringEnum(["asc", "desc"] as const).withDefault("asc"),
  key: parseAsString,
};

export type PlaybookFilterParams = Values<typeof playbookFilterParams>;

/** Parses the URL on the server, with the parsers the client hook uses. */
export const loadPlaybookFilterParams = createLoader(playbookFilterParams);

/**
 * The list request of the URL state. The page and the hook both build it here,
 * so the prefetched list sits under the key the client reads. Empty filters
 * are left out rather than sent as null.
 */
export function toPlaybookListParams(filters: PlaybookFilterParams): PlaybookListParams {
  const params: PlaybookListParams = {
    sortBy: filters.sortBy,
    sortDirection: filters.sortDirection,
  };
  if (filters.search) params.search = filters.search;
  const key = filters.key?.trim().slice(0, PLAYBOOK_KEY_MAX_LENGTH);
  if (key) params.key = key;
  return params;
}
