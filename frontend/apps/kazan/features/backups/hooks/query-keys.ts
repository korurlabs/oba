import type { BackupRunListParams, BackupSourceListParams } from "../schemas";

/*
 * Query keys of the Backup Runs page. Kept out of the "use client" hook file
 * so the page can prefetch under the exact keys the hooks read; imported from
 * a client module, every export would become a client reference that the
 * server cannot call.
 *
 * Every key holds the organization ID right after the prefix: the Axios
 * client sends the session's default organization as `X-Organization-ID`,
 * so a switch of organization reads other keys and never shows another
 * organization's backups. Sources and runs share the root, because a sync or
 * a delete of a source changes both.
 */
export const BACKUP_KEYS = {
  all: (orgId: string) => ["backups", orgId] as const,
  sources: (orgId: string, params: BackupSourceListParams) =>
    [...BACKUP_KEYS.all(orgId), "sources", params] as const,
  runs: (orgId: string, params: BackupRunListParams) =>
    [...BACKUP_KEYS.all(orgId), "runs", params] as const,
  /** The Azure connections the add dialog offers; admins only. */
  azureConnections: (orgId: string) => ["azure-connections", orgId] as const,
};
