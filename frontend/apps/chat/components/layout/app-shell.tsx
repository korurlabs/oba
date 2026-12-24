"use client";

import { forwardRef, useMemo, type ReactNode } from "react";
import { MessagesSquare } from "lucide-react";
import { useTranslations } from "next-intl";
import { AppLogo } from "@oba/shared/components/app-header/app-logo";
import { AppSwitcher } from "@oba/shared/components/app-header/app-switcher";
import { OrganizationSelector } from "@oba/shared/components/app-header/organization-selector";
import { ProfileDropdown } from "@oba/shared/components/app-header/profile-dropdown";
import { LanguageSwitcherSubMenu } from "@oba/shared/components/language-switcher";
import { ACCOUNT_LINKS } from "@oba/shared/constants/apps";
import { GrantedApp } from "@oba/shared/features/users/schema";
import { Link, usePathname } from "@oba/shared/libs/i18n/navigation";
import { useDarkMode } from "@oba/shared/features/users/hooks/use-dark-mode";
import { SkyAppShell, type SkyLinkProps, type SkyNavSection } from "@oba/ui/sky/app-shell";
import { OrganizationIdProvider } from "@oba/shared/features/organizations/hooks/use-organization-id";
import { SUPPORTED_LOCALES } from "@/lib/i18n/supported-locales";
import { AccountSessionSync } from "./account-session-sync";
import { AppAccessGate } from "./app-access-gate";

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
 * Page frame of every signed-in Chat page: the shared sky shell with Chat's
 * sections in the floating menu, and the organization selector (offering
 * the organizations that grant Chat), the app switcher and the account menu
 * in the top bar. The account session side effects run on every page, and a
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
  // The i18n pathname has the locale stripped, so it compares with the hrefs.
  const pathname = usePathname();
  // Profile is a page of the account app; Chat owns only its own screens, so
  // the user menu sends it there. Read on render, because the account origin
  // arrives with the run-time config.
  const profileHref = ACCOUNT_LINKS.profile;
  const darkMode = useDarkMode();

  const sections = useMemo(
    (): SkyNavSection[] => [
      {
        label: t("navigation"),
        items: [{ label: t("chats"), href: "/chats", icon: MessagesSquare }],
      },
    ],
    [t]
  );

  return (
    <OrganizationIdProvider organizationId={organizationId}>
      <SkyAppShell
        logo={<AppLogo appId="chat" />}
        homeLabel={tApps("chat.name")}
        menuWidthKey="chat-sidebar-width"
        actions={
          <>
            <OrganizationSelector app={GrantedApp.CHAT} />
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
        sections={sections}
        pathname={pathname}
        linkComponent={LocaleLink}
        fill
      >
        {/* Renders nothing in place and sits outside the gate, so the session
            side effects reach every page, also behind the no-access panel. */}
        <AccountSessionSync />
        <div className="min-h-0 flex-1 overflow-auto">
          <AppAccessGate>{children}</AppAccessGate>
        </div>
      </SkyAppShell>
    </OrganizationIdProvider>
  );
}
