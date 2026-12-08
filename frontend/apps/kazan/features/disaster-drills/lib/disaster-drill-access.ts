import type { OrganizationRole, UserMe } from "@oba/shared/features/users/schema";

/**
 * Roles that see the Disaster Drills register. A drill names the systems the
 * organization must be able to recover and the playbook that recovers them,
 * which a guest may not read, so a guest gets neither the sidebar row nor the
 * register, the same rule as the playbooks.
 */
const DISASTER_DRILL_READER_ROLES: readonly OrganizationRole[] = ["OWNER", "ADMIN", "MEMBER"];

/**
 * True only when it is known that the reader may not see the Disaster Drills
 * register of the selected organization: the reader's role there is not a
 * reader role. False while the user is unknown or the organization is not
 * among the reader's memberships (a stale default).
 *
 * Not marked "use client": the register page calls it on the server to skip
 * its prefetch for a guest.
 */
export function isDisasterDrillsClosed(
  me: UserMe | null | undefined,
  organizationId: string | null | undefined
): boolean {
  if (!me || !organizationId) return false;
  const role = me.organizations?.find((organization) => organization.id === organizationId)?.role;
  return !!role && !DISASTER_DRILL_READER_ROLES.includes(role);
}
