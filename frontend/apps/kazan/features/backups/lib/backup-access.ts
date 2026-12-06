import type { OrganizationRole, UserMe } from "@oba/shared/features/users/schema";

/**
 * Roles that may read the backups. The server refuses every backup call by a
 * guest (403 `ORG_SEC_003`); the client checks the same rule first, so a
 * guest sees why the page is closed instead of a load error. Writes (add,
 * sync, delete) need OWNER or ADMIN, which `isOrganizationAdmin` decides, as
 * on the compliance page.
 */
const BACKUP_READER_ROLES: readonly OrganizationRole[] = ["OWNER", "ADMIN", "MEMBER"];

/**
 * True only when it is known that the reader may not read the backups of the
 * selected organization. False while the user is unknown or the organization
 * is not among the reader's memberships (a stale default); the API decides
 * then.
 *
 * Not marked "use client": the page calls it on the server to skip its
 * prefetch for a guest.
 */
export function isBackupsClosed(
  me: UserMe | null | undefined,
  organizationId: string | null | undefined
): boolean {
  if (!me || !organizationId) return false;
  const role = me.organizations?.find((organization) => organization.id === organizationId)?.role;
  return !!role && !BACKUP_READER_ROLES.includes(role);
}
