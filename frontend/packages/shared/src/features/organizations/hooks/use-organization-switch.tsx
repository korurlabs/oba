"use client";

import { useQueryClient } from "@tanstack/react-query";
import { useSession } from "next-auth/react";
import { useTranslations } from "next-intl";
import { useState } from "react";
import { toast } from "sonner";

import { ACCOUNT_LINKS } from "../../../constants/apps";
import { markAllOrganizationQueriesStale } from "../../../hooks/use-invalidate-org-queries";
import { forgetSessionReadInFlight } from "../../../libs/auth/client-session";
import { useGetMe } from "../../users/hooks/use-get-me";
import { useUpdateMe } from "../../users/hooks/use-update-me";
import type { GrantedApp } from "../../users/schema";
import { organizationsWithApp } from "../lib/app-access";
import { managedOrganizations } from "../lib/managed-organizations";

export interface SwitchableOrganization {
  id: string;
  name: string;
}

/** Which organizations a host offers to switch to, and who holds the current one. */
export interface OrganizationSwitchOptions {
  /**
   * The app the host needs a grant for. When set, only the ACTIVE
   * organizations that grant it are offered, so a switch never lands the user
   * in an organization where the app is closed. A selected organization
   * without the grant is still named, so the user sees where they are. Without
   * it, every organization of the user is offered.
   */
  app?: GrantedApp;
  /**
   * Offer only the organizations the user manages (OWNER or ADMIN of an ACTIVE
   * organization) instead of every organization or those granting `app`.
   */
  managedOnly?: boolean;
  /**
   * The host holds the current organization itself, as an app whose session
   * carries no default organization does. The value and the list come from
   * here and the session is not read; a switch saves the default
   * organization, then calls `onSwitch`, so the other apps follow too.
   */
  controlled?: {
    organizationId: string;
    organizations: readonly SwitchableOrganization[];
    onSwitch: (organizationId: string) => void;
  };
}

export interface OrganizationSwitch {
  /** The organizations the user can switch to. */
  organizations: readonly SwitchableOrganization[];
  /** Null while no organization is chosen. */
  currentOrganizationId: string | null;
  /** Null while no organization is chosen or its name is not loaded yet. */
  currentName: string | null;
  /** The current organization's name, or the request to choose one while none is chosen or its name is not loaded yet. */
  currentLabel: string;
  /** Whether the list is loading or a switch is under way. */
  isBusy: boolean;
  switchTo: (organizationId: string) => Promise<void>;
  /** Opens the Account app's create screen; any user may create an organization. */
  createOrganization: () => void;
}

/** The organizations of the user and the switch between them, for every menu that offers it. */
export function useOrganizationSwitch({
  app,
  managedOnly = false,
  controlled,
}: OrganizationSwitchOptions): OrganizationSwitch {
  const queryClient = useQueryClient();
  const { data: session, update } = useSession();
  const { data: meResponse, isFetching } = useGetMe();
  const { mutateAsync: updateMe } = useUpdateMe();
  const [isSwitching, setIsSwitching] = useState(false);
  const t = useTranslations();

  const me = meResponse?.data;
  const allOrganizations: readonly SwitchableOrganization[] =
    controlled?.organizations ?? me?.organizations ?? [];
  const organizations: readonly SwitchableOrganization[] = controlled
    ? controlled.organizations
    : managedOnly
      ? managedOrganizations(me)
      : app
        ? organizationsWithApp(me, app)
        : allOrganizations;
  const currentOrganizationId = controlled
    ? controlled.organizationId
    : session?.user?.defaultOrganizationId || null;

  const switchTo = async (organizationId: string) => {
    if (organizationId === currentOrganizationId) {
      return;
    }
    setIsSwitching(true);
    try {
      // Saved first, so the host or the session moves only to an organization
      // the API accepted as the default: the mutation rejects when it refuses.
      await updateMe({ defaultOrganizationId: organizationId });
      if (controlled) {
        controlled.onSwitch(organizationId);
        return;
      }
      await update({
        user: {
          ...session?.user,
          defaultOrganizationId: organizationId,
        },
      });
      // A session read still under way is from before the change: later reads must not share it.
      forgetSessionReadInFlight();
      // The user stays on the current page. The cached data belongs to the
      // previous organization, so it is marked stale here, but nothing
      // refetches yet: the old page is still mounted and would call the API
      // without an organization or in one without the app. The session change
      // makes OrganizationSyncProvider refetch the queries the new
      // organization enables, after the page has rendered for it.
      await markAllOrganizationQueriesStale(queryClient);
    } catch (error) {
      console.error("[useOrganizationSwitch] organization switch failed:", error);
      toast.error(t("organizationSwitchFailed"));
    } finally {
      setIsSwitching(false);
    }
  };

  const currentName =
    allOrganizations.find((organization) => organization.id === currentOrganizationId)?.name ??
    null;

  return {
    organizations,
    currentOrganizationId,
    currentName,
    currentLabel: currentName ?? t("selectOrganization"),
    // A controlled host does not wait for the current user: its list is its own.
    isBusy: controlled ? isSwitching : isFetching || isSwitching,
    switchTo,
    createOrganization: () => window.location.assign(ACCOUNT_LINKS.newOrganization),
  };
}
