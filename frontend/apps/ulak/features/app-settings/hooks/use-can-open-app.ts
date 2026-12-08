"use client";

import { useGetMe } from "@oba/shared/features/users/hooks/use-get-me";
import { hasApp } from "@oba/shared/features/organizations/lib/app-access";
import type { GrantedApp } from "@oba/shared/features/users/schema";

/**
 * Whether the viewer can open `app` in the organization, from the current
 * user's membership. An app's settings are shown only to a viewer who can
 * open the app, so this decides whether a settings request is sent at all.
 * False while the user is unknown; the section page shows its own loading and
 * error states for the user before any app settings render.
 */
export function useCanOpenApp(organizationId: string, app: GrantedApp): boolean {
  const { data: meResponse } = useGetMe();
  const membership = meResponse?.data?.organizations?.find(
    (organization) => organization.id === organizationId
  );
  return membership ? hasApp(membership, app) : false;
}
