import type { BackupRunListParams, BackupSourceListParams } from "../schemas";

/*
 * Query keys of the Backup Runs page. Kept out of the "use client" hook file
 * so the page can prefetch under the exact keys the hooks read; imported from
 * a client module, every export would become a client reference that the
 * server cannot call. Sources and runs share the root, because a sync or a
 * delete of a source changes both.
 */
export const BACKUP_KEYS = {
  all: ["backups"] as const,
  sources: (params: BackupSourceListParams) => [...BACKUP_KEYS.all, "sources", params] as const,
  runs: (params: BackupRunListParams) => [...BACKUP_KEYS.all, "runs", params] as const,
  /** The Azure connections the add dialog offers; admins only. */
  azureConnections: ["azure-connections"] as const,
};
