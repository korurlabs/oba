"use client";

import { forwardRef, type ReactNode } from "react";
import { useTranslations } from "next-intl";
import { AppLogo } from "@oba/shared/components/app-header/app-logo";
import { AppSwitcher } from "@oba/shared/components/app-header/app-switcher";
import { OrganizationSelector } from "@oba/shared/components/app-header/organization-selector";
import { ProfileDropdown } from "@oba/shared/components/app-header/profile-dropdown";
import { LanguageSwitcherSubMenu } from "@oba/shared/components/language-switcher";
import { ACCOUNT_LINKS } from "@oba/shared/constants/apps";
import { GrantedApp } from "@oba/shared/features/users/schema";
import { useDarkMode } from "@oba/shared/features/users/hooks/use-dark-mode";
import type { SkyLinkProps } from "@oba/ui/sky/app-shell";
import { OrganizationIdProvider } from "@oba/shared/features/organizations/hooks/use-organization-id";
import { ChatDirectPanel } from "@/features/chat/components/direct/chat-direct-panel";
import { SUPPORTED_LOCALES } from "@/lib/i18n/supported-locales";
import { LiveInboxBell } from "@/features/inbox/components/live-inbox-bell";
import { AccountSessionSync } from "./account-session-sync";
import { AppAccessGate } from "./app-access-gate";
import { ChatFrame } from "./chat-frame";
import { ChatChannelListRealtimeSync, ChatMenu } from "./chat-menu";
import { ChatUnreadTitle } from "./chat-unread-title";
import { HoverPrefetchLink } from "./hover-prefetch-link";

/**
 * The top bar links through the locale-aware link, so a page keeps the
 * visitor's language.
 */
const LocaleLink = forwardRef<HTMLAnchorElement, SkyLinkProps>(function LocaleLink(
  { href, ...props },
  ref
) {
  return <HoverPrefetchLink ref={ref} href={href} {...props} />;
});

/**
 * Page frame of every signed-in Chat page: the spaces and their channels
 * beside the page, and the organization selector (offering the
 * organizations that grant Chat), the notification bell, the app switcher
 * and the account menu in the top bar. The account session side effects run on every page, and a
 * user without an organization, or in one that does not grant Chat, sees the
 * gate instead of the page.
 *
 * A channel lays out its own panes (message list, thread, composer) and
 * scrolls them itself, so every page fills the space beside the menu and
 * scrolls in its own area here.
 * `organizationId` is the default organization of the session the server
 * rendered with; see `useOrganizationId`.
 */
export function ChatAppShell({
  organizationId,
  children,
}: {
  organizationId: string | null;
  children: ReactNode;
}) {
  const t = useTranslations("sidebar");
  const tApps = useTranslations("apps");
  // Profile is a page of the account app; Chat owns only its own screens, so
  // the user menu sends it there. Read on render, because the account origin
  // arrives with the run-time config.
  const profileHref = ACCOUNT_LINKS.profile;
  const darkMode = useDarkMode();

  return (
    <OrganizationIdProvider organizationId={organizationId}>
      <ChatFrame
        logo={<AppLogo appId="chat" />}
        homeLabel={tApps("chat.name")}
        actions={
          <>
            <OrganizationSelector app={GrantedApp.CHAT} />
            <LiveInboxBell />
            <AppSwitcher currentAppId="chat" />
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
        menu={<ChatMenu />}
        linkComponent={LocaleLink}
      >
        {/* These render nothing in place and sit outside the gate, so the
            session side effects, the live channel list and the unread count
            in the tab title reach every page, also behind the no-access
            panel and while the menu is a closed sheet. */}
        <AccountSessionSync />
        <ChatChannelListRealtimeSync />
        <ChatUnreadTitle />
        <div className="min-h-0 flex-1 overflow-auto">
          <AppAccessGate>
            {children}
            {/* A dialog over every page; inside the gate, so only a reader of Chat has it. */}
            <ChatDirectPanel />
          </AppAccessGate>
        </div>
      </ChatFrame>
    </OrganizationIdProvider>
  );
}
