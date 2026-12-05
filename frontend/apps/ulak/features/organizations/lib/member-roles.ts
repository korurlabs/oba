import { ROLE_OPTIONS } from "@oba/shared/features/organizations/lib/organization-options";
import type { OrganizationRole } from "@oba/shared/features/organizations/schemas";

type RoleOption = (typeof ROLE_OPTIONS)[number];

/**
 * The roles a viewer may give a member in the role picker. Only an OWNER
 * grants OWNER, so the option is offered to an OWNER alone; the API refuses it
 * to anyone else (ORG_SEC_007) and keeps the last owner from being demoted.
 */
export function assignableMemberRoles(currentUserRole: OrganizationRole | undefined): RoleOption[] {
  return currentUserRole === "OWNER"
    ? ROLE_OPTIONS
    : ROLE_OPTIONS.filter((option) => option.value !== "OWNER");
}

/**
 * The roles an invitation may give. An owner is made by promotion only, so
 * OWNER is never offered, whoever invites; the API refuses it as well.
 */
export const INVITABLE_ROLE_OPTIONS: RoleOption[] = ROLE_OPTIONS.filter(
  (option) => option.value !== "OWNER"
);
