"use client";

import { forwardRef, useMemo, type ReactNode } from "react";
import {
  Building2,
  CalendarDays,
  Crosshair,
  FileText,
  LayoutTemplate,
  Mail,
  Megaphone,
  Send,
} from "lucide-react";
import { useTranslations } from "next-intl";
import { AppSwitcher } from "@oba/shared/components/app-header/app-switcher";
import { OrganizationSelector } from "@oba/shared/components/app-header/organization-selector";
import { ProfileDropdown } from "@oba/shared/components/app-header/profile-dropdown";
import { LanguageSwitcherSubMenu } from "@oba/shared/components/language-switcher";
import { ACCOUNT_LINKS } from "@oba/shared/constants/apps";
import { InboxBell } from "@oba/shared/features/inbox";
import { GrantedApp } from "@oba/shared/features/users/schema";
import { Link, usePathname } from "@oba/shared/libs/i18n/navigation";
import { useDarkMode } from "@oba/shared/features/users/hooks/use-dark-mode";
import { SkyAppShell, type SkyLinkProps, type SkyNavSection } from "@oba/ui/sky/app-shell";
import {
  OrganizationIdProvider,
  useOrganizationId,
} from "@oba/shared/features/organizations/hooks/use-organization-id";
import { SUPPORTED_LOCALES } from "@/lib/i18n/supported-locales";
import { AccountSessionSync } from "./account-session-sync";
import { OrganizationGate } from "./organization-gate";
import { OtakLogo } from "./otak-logo";

/**
 * The shell's menu and top bar link through the locale-aware link, so a page
 * keeps the visitor's language.
 */
const LocaleLink = forwardRef<HTMLAnchorElement, SkyLinkProps>(function LocaleLink(
  { href, ...props },
  ref
) {
  return <Link ref={ref} href={href} {...props} />;
});

/**
 * The office editor draws its own toolbars and scrolls its own document, so
 * its page takes the whole area beside the menu, edge to edge.
 */
const FILL_PATH = /^\/documents\/[^/]+\/edit$/;

/** Whether the page at this locale-stripped path fills the shell instead of the centred column. */
export function fillsShell(pathname: string): boolean {
  return FILL_PATH.test(pathname);
}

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
 * Page frame of every signed-in Otak page: the shared sky shell with Otak's
 * sections in the floating menu, and the organization selector (offering
 * the organizations that grant Otak), the notification bell of the
 * organization in use, the app switcher and the account menu in the top bar.
 * The account session side effects run on every page, and a user without an
 * organization sees the gate instead of the page.
 * `organizationId` is the default organization of the session the server
 * rendered with; see `useOrganizationId`.
 */
export function OtakAppShell({
  organizationId,
  children,
}: {
  organizationId: string | null;
  children: ReactNode;
}) {
  const t = useTranslations("sidebar");
  const tApps = useTranslations("apps");
  // The i18n pathname has the locale stripped, so it compares with the hrefs.
  const pathname = usePathname();
  // Profile is a page of the account app; Otak owns only its own screens, so
  // the user menu sends it there. Read on render, because
  // the account origin arrives with the run-time config.
  const profileHref = ACCOUNT_LINKS.profile;
  const darkMode = useDarkMode();

  const sections = useMemo(
    (): SkyNavSection[] => [
      {
        label: t("navigation"),
        items: [
          { label: t("relations"), href: "/relations", icon: Building2 },
          { label: t("outreaches"), href: "/outreaches", icon: Send },
          { label: t("mail"), href: "/mail", icon: Mail },
          { label: t("icps"), href: "/icps", icon: Crosshair },
          { label: t("documents"), href: "/documents", icon: FileText },
          { label: t("templates"), href: "/templates", icon: LayoutTemplate },
          { label: t("events"), href: "/events", icon: CalendarDays },
          { label: t("campaigns"), href: "/campaigns", icon: Megaphone },
        ],
      },
    ],
    [t]
  );

  return (
    <OrganizationIdProvider organizationId={organizationId}>
      <SkyAppShell
        logo={<OtakLogo className="h-6 w-auto sm:h-7" />}
        homeLabel={tApps("otak.name")}
        menuWidthKey="otak-sidebar-width"
        actions={
          <>
            <OrganizationSelector app={GrantedApp.OTAK} />
            <OrganizationInboxBell />
            <AppSwitcher currentAppId="otak" />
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
        pathname={pathname}
        linkComponent={LocaleLink}
        fill={fillsShell(pathname)}
      >
        <AccountSessionSync />
        <OrganizationGate>{children}</OrganizationGate>
      </SkyAppShell>
    </OrganizationIdProvider>
  );
}
