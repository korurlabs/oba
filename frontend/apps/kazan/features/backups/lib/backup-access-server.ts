/**
 * Backup access on the Next server, for the Backup Runs page. Imported by
 * server components only.
 */

import { loadServerMe } from "@/components/layout/kazan-access-server";
import { isBackupsClosed } from "./backup-access";

/**
 * The organization the page prefetches for, or null when it must not: the
 * user is unknown, or a guest of the selected organization, whom the API
 * refuses and the access gate shows the no-access state. Shares the
 * request's cached `/users/me` call with the dashboard layout.
 */
export async function backupPrefetchOrganizationId(): Promise<string | null> {
  const me = (await loadServerMe())?.data;
  const organizationId = me?.defaultOrganizationId;
  if (!organizationId || isBackupsClosed(me, organizationId)) return null;
  return organizationId;
}
