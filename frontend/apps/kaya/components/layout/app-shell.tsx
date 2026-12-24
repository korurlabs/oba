"use client";

import Image from "next/image";
import { useTranslations } from "next-intl";
import type { ReactNode } from "react";

import { AppLogo } from "@oba/shared/components/app-header/app-logo";
import { AppSwitcher } from "@oba/shared/components/app-header/app-switcher";
import { OrganizationSelector } from "@oba/shared/components/app-header/organization-selector";
import { ProfileDropdown } from "@oba/shared/components/app-header/profile-dropdown";
import { ACCOUNT_LINKS } from "@oba/shared/constants/apps";
import { InboxBell } from "@oba/shared/features/inbox";
import { useDarkMode } from "@oba/shared/features/users/hooks/use-dark-mode";
import { SkyAppShell } from "@oba/ui/sky/app-shell";

import { ChangeControl } from "@/features/versions/components/change-control";
import { ChangeModeFrame, OpenChangeProvider } from "@/features/versions/components/open-change";
import { useStoredTheme } from "@/hooks/use-stored-theme";
import { useIdentity } from "@/lib/identity/identity-context";
import type { MembershipResponse } from "@/lib/identity/schemas";

import { guardNavigation, kayaChangesItem, kayaNavSections } from "./kaya-sidebar";

export type AppShellProps = {
  children: ReactNode;
};

/**
 * The organization selector of the top bar. Kaya holds the current
 * organization itself, so the selector is controlled: it offers the
 * memberships that open Kaya, saves the choice as the default organization so
 * the other apps follow, and then switches Kaya to it.
 */
function KayaOrganizationSelector() {
  const { me, organization, switchOrganization } = useIdentity();
  const organizations = me.memberships.map((membership: MembershipResponse) => ({
    id: membership.organizationId,
    name: membership.name,
  }));

  return (
    <OrganizationSelector
      controlled={{
        organizationId: organization.organizationId,
        organizations,
        onSwitch: switchOrganization,
      }}
    />
  );
}

/**
 * Page frame: the shared sky shell with Kaya's menu, its logo, the
 * member's change, the organization selector, the notification bell of the
 * organization in use, the app switcher and the account menu with its Dark
 * mode switch in the top bar, and Changes at the foot of the menu. The
 * member's open change is known to every part of it, and change mode frames
 * the whole window. A menu link asks first while a config edit is unsaved.
 * The page takes the user's stored theme.
 */
export function AppShell({ children }: AppShellProps) {
  const t = useTranslations("shell");
  const tApps = useTranslations("apps");
  const tVersions = useTranslations("versions");
  const { organization } = useIdentity();
  const darkMode = useDarkMode();
  useStoredTheme();
  // Profile is Account's page; Kaya has none of its own. Read on render,
  // because the account origin arrives with the run-time config.
  const profileHref = ACCOUNT_LINKS.profile;

  return (
    <OpenChangeProvider>
      <SkyAppShell
        logo={<AppLogo appId="kaya" />}
        homeLabel={tApps("kaya.name")}
        menuWidthKey="kaya-sidebar-width"
        actions={
          <>
            <ChangeControl />
            <KayaOrganizationSelector />
            <InboxBell organizationId={organization.organizationId} />
            <AppSwitcher currentAppId="kaya" />
            <ProfileDropdown profileHref={profileHref} darkMode={darkMode} />
          </>
        }
        sections={kayaNavSections(t)}
        footerItems={[kayaChangesItem(t)]}
        footerMark={
          <Image
            src="/assets/korur-mark.png"
            alt=""
            aria-hidden="true"
            width={192}
            height={192}
            className="sky-watermark pointer-events-none absolute top-1/2 right-4 size-9 -translate-y-1/2 object-contain group-data-[collapsible=icon]:hidden"
          />
        }
        onNavClick={(event) => guardNavigation(tVersions, event)}
        overlay={<ChangeModeFrame />}
      >
        {children}
      </SkyAppShell>
    </OpenChangeProvider>
  );
}
