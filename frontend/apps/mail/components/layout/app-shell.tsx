"use client";

import { forwardRef, type ReactNode } from "react";
import { useTranslations } from "next-intl";
import { AppLogo } from "@oba/shared/components/app-header/app-logo";
import { AppSwitcher } from "@oba/shared/components/app-header/app-switcher";
import { OrganizationSelector } from "@oba/shared/components/app-header/organization-selector";
import { ProfileDropdown } from "@oba/shared/components/app-header/profile-dropdown";
import { LanguageSwitcherSubMenu } from "@oba/shared/components/language-switcher";
import { ACCOUNT_LINKS } from "@oba/shared/constants/apps";
import { OrganizationIdProvider } from "@oba/shared/features/organizations/hooks/use-organization-id";
import { useDarkMode } from "@oba/shared/features/users/hooks/use-dark-mode";
import { GrantedApp } from "@oba/shared/features/users/schema";
import { Link, usePathname } from "@oba/shared/libs/i18n/navigation";
import { SkyAppShell, type SkyLinkProps } from "@oba/ui/sky/app-shell";
import { MailMenu } from "@/features/mail/components/mail-menu";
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

/**
 * Page frame of every signed-in Mail page: the shared sky shell with Mail's
 * folders in the menu, and the organization selector, the app switcher and
 * the account menu in the top bar. A page fills the space beside the menu,
 * because the list and the mail scroll on their own.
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
      <SkyAppShell
        variant="floating"
        logo={<AppLogo appId="mail" />}
        homeLabel={tApps("mail.name")}
        menuWidthKey="mail-sidebar-width"
        actions={
          <>
            <OrganizationSelector app={GrantedApp.MAIL} />
            <AppSwitcher currentAppId="mail" />
            <ProfileDropdown
              // Read on render, because the account origin arrives with the run-time config.
              profileHref={ACCOUNT_LINKS.profile}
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
        menu={<MailMenu pathname={pathname} link={LocaleLink} />}
        pathname={pathname}
        linkComponent={LocaleLink}
        fill
      >
        <AccountSessionSync />
        <OrganizationGate>{children}</OrganizationGate>
        {/* Stays until a mail server is connected, because the messages say "Mail sent" as if it were. */}
        <p className="text-muted-foreground shrink-0 px-4 pb-2.5 text-center text-xs">
          {t("preview")}
        </p>
      </SkyAppShell>
    </OrganizationIdProvider>
  );
}
