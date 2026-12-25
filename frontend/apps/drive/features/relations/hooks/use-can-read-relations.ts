"use client";

import { useOrganizationId } from "@oba/shared/features/organizations/hooks/use-organization-id";
import { organizationsWithApp } from "@oba/shared/features/organizations/lib/app-access";
import { useGetMe } from "@oba/shared/features/users/hooks/use-get-me";
import { GrantedApp, type UserMe } from "@oba/shared/features/users/schema";

/**
 * Whether the user can read relations in the selected organization. Relations
 * belong to Otak and the API refuses them without Otak access, so only a
 * loaded, ACTIVE membership that grants Otak counts; while the user is unknown
 * the relation fields stay hidden instead of failing.
 */
export function canReadRelations(organizationId: string | null, me: UserMe | undefined): boolean {
  if (!organizationId) return false;
  return organizationsWithApp(me, GrantedApp.OTAK).some(
    (organization) => organization.id === organizationId
  );
}

/** `canReadRelations` for the signed-in user and the selected organization. */
export function useCanReadRelations(): boolean {
  const organizationId = useOrganizationId();
  const { data: meResponse } = useGetMe();
  return canReadRelations(organizationId, meResponse?.data);
}
