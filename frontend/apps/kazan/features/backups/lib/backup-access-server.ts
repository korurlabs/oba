/**
 * Backup access on the Next server, for the Backup Runs page. Imported by
 * server components only.
 */

import { loadServerMe } from "@/components/layout/kazan-access-server";
import { isBackupsClosed } from "./backup-access";

/**
 * True when the server knows the reader is a guest of the selected
 * organization, so the page skips its prefetch: the API would refuse it, and
 * the access gate shows the no-access state instead. Shares the request's
 * cached `/users/me` call with the dashboard layout.
 */
export async function isBackupsClosedOnServer(): Promise<boolean> {
  const me = (await loadServerMe())?.data;
  return isBackupsClosed(me, me?.defaultOrganizationId);
}
