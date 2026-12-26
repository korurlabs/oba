"use client";

import { forwardRef, type ReactNode } from "react";
import { useTranslations } from "next-intl";
import { AppLogo } from "@oba/shared/components/app-header/app-logo";
import { AppSwitcher } from "@oba/shared/components/app-header/app-switcher";
import { ProfileDropdown } from "@oba/shared/components/app-header/profile-dropdown";
import { LanguageSwitcherSubMenu } from "@oba/shared/components/language-switcher";
import { ACCOUNT_LINKS } from "@oba/shared/constants/apps";
import { InboxBell } from "@oba/shared/features/inbox";
import {
  OrganizationIdProvider,
  useOrganizationId,
} from "@oba/shared/features/organizations/hooks/use-organization-id";
import { useDarkMode } from "@oba/shared/features/users/hooks/use-dark-mode";
import { GrantedApp } from "@oba/shared/features/users/schema";
import { Link, usePathname } from "@oba/shared/libs/i18n/navigation";
import type { SkyLinkProps } from "@oba/ui/sky/app-shell";
import { Sidebar, SidebarContent, SidebarProvider, SidebarTrigger } from "@oba/ui/sky/sidebar";
import {
  SidebarResizeHandle,
  SidebarWidthProvider,
  useSidebarWidthContext,
} from "@oba/ui/sky/sidebar-width";
import { MailMenu } from "@/features/mail/components/mail-menu";
import { MailSearch } from "@/features/mail/components/mail-search";
import { SUPPORTED_LOCALES } from "@/lib/i18n/supported-locales";
import { AccountSessionSync } from "./account-session-sync";
import { OrganizationGate } from "./organization-gate";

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

/** The menu with the space on both sides of it, until the user drags it wider. */
const MENU_WIDTH = 248;

/**
 * Page frame of every signed-in Mail page. The top bar and the folders lie
 * flat on the page ground, without a line or a panel of their own, so only
 * the white panels with the mail stand out. The search is in the top bar,
 * level with the list it searches.
 * `organizationId` is the default organization of the session the server
 * rendered with; see `useOrganizationId`.
 */
export function MailAppShell({
  organizationId,
  children,
}: {
  organizationId: string | null;
  children: ReactNode;
}) {
  const t = useTranslations("menu");
  const tApps = useTranslations("apps");
  // The i18n pathname has the locale stripped, so it compares with the hrefs.
  const pathname = usePathname();
  const darkMode = useDarkMode();

  return (
    <OrganizationIdProvider organizationId={organizationId}>
      <SidebarWidthProvider storageKey="mail-sidebar-width" defaultWidth={MENU_WIDTH}>
        <MailFrame
          pathname={pathname}
          homeLabel={tApps("mail.name")}
          actions={
            <>
              <OrganizationInboxBell />
              <AppSwitcher currentAppId="mail" />
              <ProfileDropdown
                organizations={{ app: GrantedApp.MAIL }}
                // Read on render, because the account origin arrives with the run-time config.
                profileHref={ACCOUNT_LINKS.profile}
                darkMode={darkMode}
                className="[&_[data-slot=avatar-fallback]]:bg-account [&_[data-slot=avatar-fallback]]:text-account-foreground [&_[data-slot^=avatar]]:rounded-[10px]"
                extraMenuContent={
                  <LanguageSwitcherSubMenu
                    supportedLocales={SUPPORTED_LOCALES}
                    label={t("language")}
                  />
                }
              />
            </>
          }
        >
          <AccountSessionSync />
          <OrganizationGate>{children}</OrganizationGate>
        </MailFrame>
      </SidebarWidthProvider>
    </OrganizationIdProvider>
  );
}

/**
 * The notifications bell for the organization the user works in. It reads the
 * organization through the provider, so it renders inside the shell, never in
 * `MailAppShell` itself.
 */
function OrganizationInboxBell() {
  return <InboxBell organizationId={useOrganizationId()} />;
}

/**
 * The top bar over the menu and the page, which fills the space beside the
 * menu, because the list and the mail scroll on their own. In a narrow window
 * the menu is a sheet, opened from the top bar, and the search has a line of
 * its own. The bar's start is as wide as the menu, whatever width the user
 * gave it, so the search stays level with the list.
 */
function MailFrame({
  pathname,
  homeLabel,
  actions,
  children,
}: {
  pathname: string;
  homeLabel: string;
  actions: ReactNode;
  children: ReactNode;
}) {
  const { providerStyle, providerClassName } = useSidebarWidthContext();
  return (
    <SidebarProvider style={providerStyle} className={providerClassName}>
      <div className="flex h-svh w-full flex-col overflow-hidden">
        <header className="relative z-20 flex shrink-0 flex-wrap items-center gap-x-2 px-3 md:h-16 md:flex-nowrap md:px-5">
          <SidebarTrigger className="md:hidden" />
          <div className="flex h-14 shrink-0 items-center md:w-[calc(var(--sidebar-width)-1.75rem)]">
            <LocaleLink href="/" aria-label={homeLabel}>
              <AppLogo appId="mail" />
            </LocaleLink>
          </div>
          <MailSearch
            pathname={pathname}
            className="order-last mb-3 w-full sm:w-full md:order-none md:mb-0 md:w-[480px] md:min-w-40"
          />
          <div className="ml-auto flex min-w-0 items-center gap-2 md:shrink-0">{actions}</div>
        </header>
        <div className="flex min-h-0 flex-1">
          {/* Starts a little above the page, so the first button has room for its focus ring. */}
          <Sidebar
            variant="floating"
            collapsible="icon"
            style={{ top: "3.75rem", bottom: 0, height: "auto" }}
          >
            <SidebarContent className="gap-6 px-4 pt-1 pb-4 group-data-[collapsible=icon]:px-2">
              <MailMenu pathname={pathname} link={LocaleLink} />
            </SidebarContent>
            <SidebarResizeHandle />
          </Sidebar>
          <main className="flex min-w-0 flex-1 flex-col overflow-hidden">{children}</main>
        </div>
      </div>
    </SidebarProvider>
  );
}
