"use client";

import { forwardRef, type ReactNode } from "react";
import { Settings } from "lucide-react";
import { useTranslations } from "next-intl";
import { AppLogo } from "@oba/shared/components/app-header/app-logo";
import { AppSwitcher } from "@oba/shared/components/app-header/app-switcher";
import { OrganizationSelector } from "@oba/shared/components/app-header/organization-selector";
import { ProfileDropdown } from "@oba/shared/components/app-header/profile-dropdown";
import { LanguageSwitcherSubMenu } from "@oba/shared/components/language-switcher";
import { ACCOUNT_LINKS } from "@oba/shared/constants/apps";
import { InboxBell } from "@oba/shared/features/inbox";
import { useOrganizationId } from "@oba/shared/features/organizations/hooks/use-organization-id";
import { GrantedApp } from "@oba/shared/features/users/schema";
import { usePathname } from "@oba/shared/libs/i18n/navigation";
import { SkyAppShell, type SkyLinkProps, type SkyNavItem } from "@oba/ui/sky/app-shell";
import { ChatDirectBubble } from "@/features/chat/components/direct/chat-direct-bubble";
import { ChatDirectToolbarButton } from "@/features/chat/components/direct/chat-direct-toolbar-button";
import { InboxRealtimeSync } from "@/features/inbox/components/inbox-realtime-sync";
import { IncidentAlertWatcher } from "@/features/incidents/components/incident-alert-watcher";
import { SUPPORTED_LOCALES } from "@/lib/i18n/supported-locales";
import { useDarkMode } from "@oba/shared/features/users/hooks/use-dark-mode";
import { AccountSessionSync } from "./account-session-sync";
import { AppAccessGate } from "./app-access-gate";
import { ChatUnreadTitle } from "./chat-unread-title";
import { HoverPrefetchLink } from "./hover-prefetch-link";
import { KazanMenu } from "./kazan-menu";

/**
 * The shell's menu and top bar link through the locale-aware link, so a page
 * keeps the visitor's language.
 */
const LocaleLink = forwardRef<HTMLAnchorElement, SkyLinkProps>(function LocaleLink(
  { href, ...props },
  ref
) {
  return <HoverPrefetchLink ref={ref} href={href} {...props} />;
});

/**
 * The Settings link of the menu's foot opens the Kazan-only settings, whose
 * tab row links on to the account app's general settings. The link stands
 * for every `/settings` page.
 */
const SETTINGS_HREF = "/settings/columns";

function isSettingsPath(pathname: string): boolean {
  return pathname === "/settings" || pathname.startsWith("/settings/");
}

/**
 * Page frame of every signed-in Kazan page: the shared sky shell with
 * Kazan's navigation and board tree as its menu and Settings at the menu's
 * foot, and the organization selector (offering the organizations that grant
 * Kazan), the notification bell of the organization in use, the app switcher
 * and the account menu in the top bar.
 *
 * The viewer resizes the menu by dragging its right edge, so nested board
 * names fit, and the width is remembered in this browser. On a wide window the
 * menu is always shown; the top bar's toggle opens it as a sheet only on a
 * narrow one, as in the other apps. Boards lay out and scroll their own
 * panes, so the page fills the space beside the menu and scrolls in its own
 * area here.
 */
export function KazanAppShell({ children }: { children: ReactNode }) {
  const t = useTranslations("sidebar");
  const tApps = useTranslations("apps");
  // The i18n pathname has the locale stripped, so it compares with the hrefs.
  const pathname = usePathname();
  const darkMode = useDarkMode();
  const organizationId = useOrganizationId();
  // Profile is a page of the account app, read on render because the account
  // origin arrives with the run-time config.
  const profileHref = ACCOUNT_LINKS.profile;
  const footerItems: SkyNavItem[] = [
    { label: t("settings"), href: SETTINGS_HREF, icon: Settings, isActive: isSettingsPath },
  ];

  return (
    <SkyAppShell
      logo={<AppLogo appId="kazan" />}
      homeLabel={tApps("kazan.name")}
      homeHref="/home"
      linkComponent={LocaleLink}
      pathname={pathname}
      fill
      // The key predates the shared shell; keeping it keeps every viewer's stored width.
      menuWidthKey="kazan-sidebar-width"
      actions={
        <>
          <OrganizationSelector app={GrantedApp.KAZAN} />
          {/* Shown only while the direct messages are pinned to the top bar. */}
          <ChatDirectToolbarButton />
          <InboxBell organizationId={organizationId} />
          <AppSwitcher currentAppId="kazan" />
          <ProfileDropdown
            profileHref={profileHref}
            darkMode={darkMode}
            extraMenuContent={
              <LanguageSwitcherSubMenu supportedLocales={SUPPORTED_LOCALES} label={t("language")} />
            }
          />
        </>
      }
      menu={<KazanMenu />}
      footerItems={footerItems}
    >
      {/* These render nothing in place and sit outside the gate, so the
          session side effects, the alert for open P1 and P2 incidents, the
          unread count in the tab title and the live count of the notification
          bell reach every page, also behind the no-access panel and while the
          menu is a closed sheet. */}
      <AccountSessionSync />
      <IncidentAlertWatcher />
      <ChatUnreadTitle />
      <InboxRealtimeSync />
      {/* The page area scrolls on its own and shows the shared sky page
          background; tables on it are solid plates (see .kazan-canvas). */}
      <div className="kazan-canvas min-h-0 flex-1 overflow-auto">
        {/* One gate holds the page and the ticket dialog, so an organization
            without Kazan shows one panel and no dialog over it. The dialog
            renders through a portal, so the scroll area does not clip it. */}
        <AppAccessGate>
          {children}
          {/* Floats over every page through a portal; inside the gate, so only a reader of Kazan has it. */}
          <ChatDirectBubble />
        </AppAccessGate>
      </div>
    </SkyAppShell>
  );
}
