import { createLoader, parseAsInteger, parseAsString, parseAsStringEnum } from "nuqs/server";
import type { Values } from "nuqs";
import { filtersSearchParams } from "@oba/shared/constants/search-params";
import {
  BACKUP_RUN_DEFAULT_PAGE_SIZE,
  BACKUP_RUN_STARTED_BY,
  type BackupRunStartedBy,
  type BackupRunListParams,
  type BackupSortDirection,
  type BackupSourceListParams,
} from "../schemas";

/*
 * The URL state of the Backups page. Kept out of the "use client" hook
 * so the page parses the same keys on the server and prefetches the lists
 * the client then reads. Both lists live on one page, so the run list keeps
 * the shared list keys and the source list's sort has keys of its own.
 */

/** Newest first: the default order of the run list. */
export const DEFAULT_BACKUP_RUN_SORT_BY = "startedAt";

/** By name, A first: the default order of the source list. */
export const DEFAULT_BACKUP_SOURCE_SORT_BY = "name";
export const DEFAULT_BACKUP_SOURCE_SORT_DIRECTION: BackupSortDirection = "asc";

const SORT_DIRECTIONS: BackupSortDirection[] = ["asc", "desc"];

/**
 * Paging and sort of the run list from the shared list keys, newest first by
 * default; `sourceId` and `startedBy` narrow it to one source and to runs
 * started by the schedule or by hand.
 */
export const backupRunFilterParams = {
  page: filtersSearchParams.page,
  amount: parseAsInteger.withDefault(BACKUP_RUN_DEFAULT_PAGE_SIZE),
  sortBy: parseAsString.withDefault(DEFAULT_BACKUP_RUN_SORT_BY),
  sortDirection: filtersSearchParams.sortDirection,
  sourceId: parseAsString,
  startedBy: parseAsStringEnum<BackupRunStartedBy>([...BACKUP_RUN_STARTED_BY]),
};

/** The sort of the source list, which is not paged; by name, A first, by default. */
export const backupSourceFilterParams = {
  sourcesSortBy: parseAsString.withDefault(DEFAULT_BACKUP_SOURCE_SORT_BY),
  sourcesSortDirection: parseAsStringEnum<BackupSortDirection>(SORT_DIRECTIONS).withDefault(
    DEFAULT_BACKUP_SOURCE_SORT_DIRECTION
  ),
};

export type BackupRunFilterParams = Values<typeof backupRunFilterParams>;
export type BackupSourceFilterParams = Values<typeof backupSourceFilterParams>;

/** Parse the URL on the server, with the parsers the client hooks use. */
export const loadBackupRunFilterParams = createLoader(backupRunFilterParams);
export const loadBackupSourceFilterParams = createLoader(backupSourceFilterParams);

/**
 * The run list request of the URL state. The page and the hook both build it
 * here, so the prefetched page sits under the key the client reads. The sort
 * is always sent; an empty filter is left out rather than sent as null.
 */
export function toBackupRunListParams(filters: BackupRunFilterParams): BackupRunListParams {
  const params: BackupRunListParams = {
    page: filters.page,
    amount: filters.amount,
    sortBy: filters.sortBy,
    sortDirection: filters.sortDirection,
  };
  if (filters.sourceId) params.sourceId = filters.sourceId;
  if (filters.startedBy) params.startedBy = filters.startedBy;
  return params;
}

/** The source list request of the URL state, built here for the page and the hook alike. */
export function toBackupSourceListParams(
  filters: BackupSourceFilterParams
): BackupSourceListParams {
  return { sortBy: filters.sourcesSortBy, sortDirection: filters.sourcesSortDirection };
}
