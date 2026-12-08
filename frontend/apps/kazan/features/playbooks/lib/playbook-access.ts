import type { OrganizationRole, UserMe } from "@oba/shared/features/users/schema";
import { isOrganizationAdmin } from "@/features/updates/lib/organization-admin";

/**
 * Roles that may read the playbooks. A playbook spells out how the
 * organization recovers its systems, so the server refuses every playbook
 * call by a guest (403 `ORG_SEC_003`). The client checks the same rule first,
 * so a guest sees why the page is closed instead of a load error, and no
 * sidebar row.
 */
const PLAYBOOK_READER_ROLES: readonly OrganizationRole[] = ["OWNER", "ADMIN", "MEMBER"];

/**
 * True only when it is known that the reader may not read the playbooks of
 * the selected organization: the reader's role there is not a reader role.
 * False while the user is unknown or the organization is not among the
 * reader's memberships (a stale default); the API decides then.
 *
 * Not marked "use client": the playbook pages call it on the server to skip
 * their prefetch for a guest.
 */
export function isPlaybooksClosed(
  me: UserMe | null | undefined,
  organizationId: string | null | undefined
): boolean {
  if (!me || !organizationId) return false;
  const role = me.organizations?.find((organization) => organization.id === organizationId)?.role;
  return !!role && !PLAYBOOK_READER_ROLES.includes(role);
}

/**
 * True when the reader may create, edit and delete playbooks: an OWNER or
 * ADMIN of the selected organization, as the server requires for every
 * playbook write.
 */
export function canWritePlaybooks(me: UserMe | null | undefined): boolean {
  return isOrganizationAdmin(me, me?.defaultOrganizationId);
}
