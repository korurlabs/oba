import {
  BACKUP_RUN_DEFAULT_PAGE_SIZE,
  type BackupRunKind,
  type BackupRunListParams,
} from "../schemas";

/** The run filters the page holds; null is "all". */
export interface BackupRunFilters {
  page: number;
  amount: number;
  sourceId: string | null;
  kind: BackupRunKind | null;
}

export const DEFAULT_BACKUP_RUN_FILTERS: BackupRunFilters = {
  page: 1,
  amount: BACKUP_RUN_DEFAULT_PAGE_SIZE,
  sourceId: null,
  kind: null,
};

/**
 * The run list request of the page's filters. The page and the server
 * prefetch both build it here, so the prefetched page sits under the key the
 * client reads. An "all" filter is left out rather than sent as null.
 */
export function toBackupRunListParams(filters: BackupRunFilters): BackupRunListParams {
  return {
    page: filters.page,
    amount: filters.amount,
    ...(filters.sourceId ? { sourceId: filters.sourceId } : {}),
    ...(filters.kind ? { kind: filters.kind } : {}),
  };
}
