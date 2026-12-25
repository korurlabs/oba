"use client";

import { useAccountSessionSync } from "@oba/shared/features/users/hooks/use-account-session-sync";
import { useAccountOrganizationSync } from "@/hooks/use-account-organization-sync";

/**
 * Runs the account session side effects (pending-invitation session sync,
 * stored-theme sync, organization sync) on every page of the Mail shell and renders nothing.
 */
export function AccountSessionSync() {
  useAccountSessionSync();
  useAccountOrganizationSync();
  return null;
}
