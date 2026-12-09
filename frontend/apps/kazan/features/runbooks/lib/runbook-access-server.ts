/**
 * Runbook access on the Next server, for the runbook pages. Imported by
 * server components only.
 */

import { loadServerMe } from "@/components/layout/kazan-access-server";
import { isRunbooksClosed } from "./runbook-access";

/**
 * True when the server knows the reader is a guest of the selected
 * organization, so the page skips its prefetch: the API would refuse it, and
 * the access gate shows the no-access state instead. Shares the request's
 * cached `/users/me` call with the dashboard layout.
 */
export async function isRunbooksClosedOnServer(): Promise<boolean> {
  const me = (await loadServerMe())?.data;
  return isRunbooksClosed(me, me?.defaultOrganizationId);
}
