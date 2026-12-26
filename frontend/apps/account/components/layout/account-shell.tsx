"use client";

import { useTranslations } from "next-intl";
import { Bell, Building2, Mail, Settings2, ShieldCheck, User } from "lucide-react";
import type { ReactNode } from "react";
import { AppLogo } from "@oba/shared/components/app-header/app-logo";
import { AppSwitcher } from "@oba/shared/components/app-header/app-switcher";
import { OrganizationSelector } from "@oba/shared/components/app-header/organization-selector";
import { ProfileDropdown } from "@oba/shared/components/app-header/profile-dropdown";
import { LanguageSwitcherSubMenu } from "@oba/shared/components/language-switcher";
import { InboxBell } from "@oba/shared/features/inbox";
import { useOrganizationId } from "@oba/shared/features/organizations/hooks/use-organization-id";
import { Link, usePathname } from "@oba/shared/libs/i18n/navigation";
import { useDarkMode } from "@oba/shared/features/users/hooks/use-dark-mode";
import { SkyAppShell, type SkyNavSection } from "@oba/ui/sky/app-shell";
import type { SkyMenuState } from "@oba/ui/sky/menu-state";
import { SUPPORTED_LOCALES } from "@/lib/i18n/supported-locales";
import { AccountSessionSync } from "./account-session-sync";

/**
 * The profile lives at `/`, the root of this app, so the user menu cannot use
 * the `/profile` default of `ProfileDropdown`.
 */
const PROFILE_HREF = "/";

/**
 * Page frame of every signed-in Account page, shared by the gateway profile
 * page and the dashboard layout: the shared sky shell with the profile, the
 * organizations, security, notifications and invitations in the menu, Settings
 * at its foot, and the organization selector (every organization of the user,
 * as Account is open in each), the notification bell of the organization in
 * use, the app switcher and the account menu in the top bar. The links and the
 * active page go through the locale-aware navigation, so a locale prefix
 * neither breaks a link nor hides the page in view. `menuState` is the menu as
 * the viewer left it, read from the request on the server.
 */
export function AccountShell({
  menuState,
  children,
}: {
  menuState?: SkyMenuState;
  children: ReactNode;
}) {
  const t = useTranslations("sidebar");
  const tApps = useTranslations("apps");
  const pathname = usePathname();
  const darkMode = useDarkMode();
  const organizationId = useOrganizationId();

  const sections: readonly SkyNavSection[] = [
    {
      label: t("navigation"),
      items: [
        { label: t("profile"), href: "/", icon: User },
        { label: t("organizations"), href: "/organizations", icon: Building2 },
        { label: t("security"), href: "/security", icon: ShieldCheck },
        { label: t("notifications"), href: "/notifications", icon: Bell },
        { label: t("invitations"), href: "/invitations", icon: Mail },
      ],
    },
  ];

  return (
    <SkyAppShell
      logo={<AppLogo appId="account" />}
      homeLabel={tApps("account.name")}
      menuWidthKey="account-sidebar-width"
      menuState={menuState}
      actions={
        <>
          <OrganizationSelector />
          <InboxBell organizationId={organizationId} />
          <AppSwitcher currentAppId="account" />
          <ProfileDropdown
            profileHref={PROFILE_HREF}
            darkMode={darkMode}
            extraMenuContent={
              <LanguageSwitcherSubMenu supportedLocales={SUPPORTED_LOCALES} label={t("language")} />
            }
          />
        </>
      }
      sections={sections}
      footerItems={[{ label: t("settings"), href: "/settings", icon: Settings2 }]}
      pathname={pathname}
      linkComponent={Link}
      overlay={<AccountSessionSync />}
    >
      {children}
    </SkyAppShell>
  );
}
