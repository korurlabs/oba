import type { BackupSortDirection, BackupSourceListParams } from "../schemas";

/** By name, A first: the default order of the source list. */
export const DEFAULT_BACKUP_SOURCE_SORT_BY = "name";
export const DEFAULT_BACKUP_SOURCE_SORT_DIRECTION: BackupSortDirection = "asc";

/** The source sort the page holds. */
export interface BackupSourceSort {
  sortBy: string;
  sortDirection: BackupSortDirection;
}

export const DEFAULT_BACKUP_SOURCE_SORT: BackupSourceSort = {
  sortBy: DEFAULT_BACKUP_SOURCE_SORT_BY,
  sortDirection: DEFAULT_BACKUP_SOURCE_SORT_DIRECTION,
};

/**
 * The source list request of the page's sort. The page and the server
 * prefetch both build it here, so the prefetched list sits under the key the
 * client reads.
 */
export function toBackupSourceListParams(sort: BackupSourceSort): BackupSourceListParams {
  return { sortBy: sort.sortBy, sortDirection: sort.sortDirection };
}
