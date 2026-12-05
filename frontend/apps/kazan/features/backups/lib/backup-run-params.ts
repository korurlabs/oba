import {
  BACKUP_RUN_DEFAULT_PAGE_SIZE,
  type BackupRunKind,
  type BackupRunListParams,
  type BackupSortDirection,
} from "../schemas";

/** Newest first: the default order of the run list. */
export const DEFAULT_BACKUP_RUN_SORT_BY = "completedAt";
export const DEFAULT_BACKUP_RUN_SORT_DIRECTION: BackupSortDirection = "desc";

/** The run filters and sort the page holds; a null filter is "all". */
export interface BackupRunFilters {
  page: number;
  amount: number;
  sortBy: string;
  sortDirection: BackupSortDirection;
  sourceId: string | null;
  kind: BackupRunKind | null;
}

export const DEFAULT_BACKUP_RUN_FILTERS: BackupRunFilters = {
  page: 1,
  amount: BACKUP_RUN_DEFAULT_PAGE_SIZE,
  sortBy: DEFAULT_BACKUP_RUN_SORT_BY,
  sortDirection: DEFAULT_BACKUP_RUN_SORT_DIRECTION,
  sourceId: null,
  kind: null,
};

/**
 * The run list request of the page's filters. The page and the server
 * prefetch both build it here, so the prefetched page sits under the key the
 * client reads. The sort is always sent; an "all" filter is left out rather
 * than sent as null.
 */
export function toBackupRunListParams(filters: BackupRunFilters): BackupRunListParams {
  return {
    page: filters.page,
    amount: filters.amount,
    sortBy: filters.sortBy,
    sortDirection: filters.sortDirection,
    ...(filters.sourceId ? { sourceId: filters.sourceId } : {}),
    ...(filters.kind ? { kind: filters.kind } : {}),
  };
}
