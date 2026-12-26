"use client";

import {
  Bot,
  KeyRound,
  Landmark,
  Laptop,
  Mail,
  Plug,
  Settings2,
  Users,
  UsersRound,
} from "lucide-react";
import { useTranslations } from "next-intl";
import type { ReactNode } from "react";
import { AppLogo } from "@oba/shared/components/app-header/app-logo";
import { AppSwitcher } from "@oba/shared/components/app-header/app-switcher";
import { OrganizationSelector } from "@oba/shared/components/app-header/organization-selector";
import { ProfileDropdown } from "@oba/shared/components/app-header/profile-dropdown";
import { LanguageSwitcherSubMenu } from "@oba/shared/components/language-switcher";
import { ACCOUNT_LINKS } from "@oba/shared/constants/apps";
import { InboxBell } from "@oba/shared/features/inbox";
import { Link, usePathname } from "@oba/shared/libs/i18n/navigation";
import { useDarkMode } from "@oba/shared/features/users/hooks/use-dark-mode";
import { SkyAppShell, type SkyNavItem, type SkyNavSection } from "@oba/ui/sky/app-shell";
import type { SkyMenuState } from "@oba/ui/sky/menu-state";
import { OrganizationIdProvider, useOrganizationId } from "@/hooks/use-organization-id";
import { SUPPORTED_LOCALES } from "@/lib/i18n/supported-locales";
import { AccountSessionSync } from "./account-session-sync";
import { OrganizationGate } from "./organization-gate";
import { UlakAccessGate } from "./ulak-access-gate";

/**
 * The notification bell of the organization in use. It is a component of its
 * own because the shell renders the organization's provider itself: only a
 * component below that provider can read the organization, which follows a
 * switch in the browser while the shell's own `organizationId` does not.
 */
function OrganizationInboxBell() {
  const organizationId = useOrganizationId();
  return <InboxBell organizationId={organizationId} />;
}

/**
 * Page frame of every signed-in Ulak page: the shared sky shell with Ulak's
 * wordmark, the organization selector, the notification bell of the
 * organization in use, the app switcher and the account menu in the top bar,
 * and the pages of the current organization in the menu. Every page
 * administers the organization chosen in the header, so the gate shows the
 * page only for one the user manages. It also keeps the session in step with
 * the account app and sends a user who manages no organization to the
 * no-access page.
 *
 * `organizationId` is the default organization of the session the server
 * rendered with, so the first render keys its queries as the server did.
 * `menuState` is the menu as the viewer left it, read from the same request.
 */
export function UlakShell({
  organizationId,
  menuState,
  children,
}: {
  organizationId: string | null;
  menuState?: SkyMenuState;
  children: ReactNode;
}) {
  const t = useTranslations("sidebar");
  const tApps = useTranslations("apps");
  // The i18n pathname has the locale prefix stripped, so it compares with the hrefs.
  const pathname = usePathname();
  const appName = tApps("ulak.name");
  // Profile is a page of the account app; Ulak owns only the organization
  // screens, so the user menu sends it there. Read on render, because the
  // account origin arrives with the run-time config.
  const profileHref = ACCOUNT_LINKS.profile;
  const darkMode = useDarkMode();

  const sections: readonly SkyNavSection[] = [
    {
      label: t("navigation"),
      items: [
        { label: t("agents"), href: "/agents", icon: Bot },
        { label: t("humans"), href: "/humans", icon: Users },
        { label: t("groups"), href: "/groups", icon: UsersRound },
        { label: t("legalEntities"), href: "/legal-entities", icon: Landmark },
        { label: t("devices"), href: "/devices", icon: Laptop },
        { label: t("access"), href: "/access", icon: KeyRound },
        { label: t("invitations"), href: "/invitations", icon: Mail },
      ],
    },
  ];
  // Integrations sits directly above Organization settings: both configure the
  // organization itself rather than one of its parts.
  const footerItems: readonly SkyNavItem[] = [
    { label: t("integrations"), href: "/integrations", icon: Plug },
    { label: t("organizationSettings"), href: "/settings", icon: Settings2 },
  ];

  return (
    <OrganizationIdProvider organizationId={organizationId}>
      <AccountSessionSync />
      <UlakAccessGate />
      <SkyAppShell
        logo={<AppLogo appId="ulak" />}
        homeLabel={appName}
        menuWidthKey="ulak-sidebar-width"
        menuState={menuState}
        actions={
          <>
            <OrganizationSelector managedOnly />
            <OrganizationInboxBell />
            <AppSwitcher currentAppId="ulak" />
            <ProfileDropdown
              profileHref={profileHref}
              darkMode={darkMode}
              extraMenuContent={
                <LanguageSwitcherSubMenu
                  supportedLocales={SUPPORTED_LOCALES}
                  label={t("language")}
                />
              }
            />
          </>
        }
        sections={sections}
        footerItems={footerItems}
        pathname={pathname}
        linkComponent={Link}
      >
        <OrganizationGate>{children}</OrganizationGate>
      </SkyAppShell>
    </OrganizationIdProvider>
  );
}
