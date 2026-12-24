"use client";

import { useGetMe } from "@oba/shared/features/users/hooks/use-get-me";
import type { OrganizationRole } from "@oba/shared/features/users/schema";
import { useOrganizationId } from "@oba/shared/features/organizations/hooks/use-organization-id";

/**
 * Roles that may manage document templates: create, edit and delete them.
 * Other members only preview and use a template. The server enforces the
 * same rule (403 otherwise), so this only decides which controls to show.
 */
const ADMIN_ROLES: readonly OrganizationRole[] = ["OWNER", "ADMIN"];

/**
 * True when the user is OWNER or ADMIN of the current organization. False
 * while the user loads, so admin controls appear only once the role is known.
 */
export function useIsOrganizationAdmin(): boolean {
  const organizationId = useOrganizationId();
  const { data: meResponse } = useGetMe();
  const role = meResponse?.data?.organizations?.find(
    (organization) => organization.id === organizationId
  )?.role;
  return role !== undefined && ADMIN_ROLES.includes(role);
}
