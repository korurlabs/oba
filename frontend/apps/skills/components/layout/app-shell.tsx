"use client";

import { useTranslations } from "next-intl";
import type { ReactNode } from "react";

import { AppLogo } from "@oba/shared/components/app-header/app-logo";
import { AppSwitcher } from "@oba/shared/components/app-header/app-switcher";
import { ProfileDropdown } from "@oba/shared/components/app-header/profile-dropdown";
import { ACCOUNT_LINKS } from "@oba/shared/constants/apps";
import { InboxBell } from "@oba/shared/features/inbox";
import { useDarkMode } from "@oba/shared/features/users/hooks/use-dark-mode";
import { SkyAppShell } from "@oba/ui/sky/app-shell";
import type { SkyMenuState } from "@oba/ui/sky/menu-state";

import { ChangeControl } from "@/features/versions/components/change-control";
import { ChangeModeFrame, OpenChangeProvider } from "@/features/versions/components/open-change";
import { useStoredTheme } from "@/hooks/use-stored-theme";
import { useIdentity } from "@/lib/identity/identity-context";
import type { MembershipResponse } from "@/lib/identity/schemas";

import { guardNavigation, skillsChangesItem, skillsNavSections } from "./skills-sidebar";

export type AppShellProps = {
  /** The menu as the viewer left it, read from the request on the server. */
  menuState?: SkyMenuState;
  children: ReactNode;
};

/**
 * The account menu with the organizations of the member. Skills holds the
 * current organization itself, so the switch is controlled: it offers the
 * memberships that open Skills, saves the choice as the default organization so
 * the other apps follow, and then switches Skills to it.
 */
function SkillsProfileDropdown() {
  const { me, organization, switchOrganization } = useIdentity();
  const darkMode = useDarkMode();
  const organizations = me.memberships.map((membership: MembershipResponse) => ({
    id: membership.organizationId,
    name: membership.name,
  }));

  return (
    <ProfileDropdown
      // Profile is Account's page; Skills has none of its own. Read on render,
      // because the account origin arrives with the run-time config.
      profileHref={ACCOUNT_LINKS.profile}
      darkMode={darkMode}
      organizations={{
        controlled: {
          organizationId: organization.organizationId,
          organizations,
          onSwitch: switchOrganization,
        },
      }}
    />
  );
}

/**
 * Page frame: the shared sky shell with Skills' menu, its logo, the
 * member's change, the notification bell of the organization in use, the app
 * switcher and the account menu with the member's organizations and its Dark
 * mode switch in the top bar, and Changes at the foot of the menu. The
 * member's open change is known to every part of it, and change mode frames
 * the whole window. A menu link asks first while a config edit is unsaved.
 * The page takes the user's stored theme.
 */
export function AppShell({ menuState, children }: AppShellProps) {
  const t = useTranslations("shell");
  const tApps = useTranslations("apps");
  const tVersions = useTranslations("versions");
  const { organization } = useIdentity();
  useStoredTheme();

  return (
    <OpenChangeProvider>
      <SkyAppShell
        logo={<AppLogo appId="skills" />}
        homeLabel={tApps("skills.name")}
        menuWidthKey="skills-sidebar-width"
        menuState={menuState}
        actions={
          <>
            <ChangeControl />
            <InboxBell organizationId={organization.organizationId} />
            <AppSwitcher currentAppId="skills" />
            <SkillsProfileDropdown />
          </>
        }
        sections={skillsNavSections(t)}
        footerItems={[skillsChangesItem(t)]}
        onNavClick={(event) => guardNavigation(tVersions, event)}
        overlay={<ChangeModeFrame />}
      >
        {children}
      </SkyAppShell>
    </OpenChangeProvider>
  );
}
