import type { UserMe } from "@oba/shared/features/users/schema";
import { canWriteRunbooks, isRunbooksClosed } from "@/features/runbooks/lib/runbook-access";

/**
 * Playbooks follow the runbook rule on the server: every member reads them,
 * a guest gets none (403 `ORG_SEC_003`), and only an OWNER or ADMIN writes
 * them. A playbook names the runbooks that recover the organization's
 * systems, so it is closed to exactly the readers the runbooks are closed to.
 *
 * Not marked "use client": the playbook pages call it on the server to skip
 * their prefetch for a guest.
 */
export function isPlaybooksClosed(
  me: UserMe | null | undefined,
  organizationId: string | null | undefined
): boolean {
  return isRunbooksClosed(me, organizationId);
}

/** True when the reader may create, edit and delete playbooks. */
export function canWritePlaybooks(me: UserMe | null | undefined): boolean {
  return canWriteRunbooks(me);
}
