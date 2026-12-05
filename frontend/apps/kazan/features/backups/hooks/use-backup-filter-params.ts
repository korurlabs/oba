"use client";

import { useQueryStates } from "nuqs";
import { backupRunFilterParams, backupSourceFilterParams } from "./backup-filter-params";

export {
  backupRunFilterParams,
  backupSourceFilterParams,
  toBackupRunListParams,
  toBackupSourceListParams,
  type BackupRunFilterParams,
  type BackupSourceFilterParams,
} from "./backup-filter-params";

export function useBackupRunFilterParams() {
  return useQueryStates(backupRunFilterParams);
}

export function useBackupSourceFilterParams() {
  return useQueryStates(backupSourceFilterParams);
}
