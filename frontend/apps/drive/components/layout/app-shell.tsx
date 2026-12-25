"use client";

import { forwardRef, useMemo, type ReactNode } from "react";
import { FileText, LayoutTemplate } from "lucide-react";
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
import { DocumentUploadProgress } from "@/features/documents/components/document-upload-progress";
import {
  LibraryActionsProvider,
  useLibraryActions,
} from "@/features/documents/components/library-actions";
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
 * The office editor draws its own toolbars and scrolls its own document, so
 * its page takes the whole area beside the menu, edge to edge.
 */
const FILL_PATH = /^\/documents\/[^/]+\/edit$/;

/** Whether the page at this locale-stripped path fills the shell instead of the centred column. */
export function fillsShell(pathname: string): boolean {
  return FILL_PATH.test(pathname);
}

/**
 * Page frame of every signed-in Drive page: the shared sky shell with Drive's
 * sections in the floating menu, and the organization selector (offering
 * the organizations that grant Drive), the app switcher and the account menu
 * in the top bar. The account session side effects run on every page, and a
 * user without an organization, or in one that does not grant Drive, sees the
 * gate instead of the page. The folders of the library are browsed inside
 * the documents page.
 * `organizationId` is the default organization of the session the server
 * rendered with; see `useOrganizationId`.
 */
export function DriveAppShell({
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
  // Profile is a page of the account app; Drive owns only its own screens, so
  // the user menu sends it there. Read on render, because
  // the account origin arrives with the run-time config.
  const profileHref = ACCOUNT_LINKS.profile;
  const darkMode = useDarkMode();

  const sections = useMemo(
    (): SkyNavSection[] => [
      {
        label: t("navigation"),
        items: [
          { label: t("documents"), href: "/documents", icon: FileText },
          { label: t("templates"), href: "/templates", icon: LayoutTemplate },
        ],
      },
    ],
    [t]
  );

  return (
    <OrganizationIdProvider organizationId={organizationId}>
      <SkyAppShell
        logo={<AppLogo appId="drive" />}
        homeLabel={tApps("drive.name")}
        menuWidthKey="drive-sidebar-width"
        actions={
          <>
            <OrganizationSelector app={GrantedApp.DRIVE} />
            <AppSwitcher currentAppId="drive" />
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
        <AppAccessGate>
          <LibraryActionsProvider>
            <UploadProgress />
            {children}
          </LibraryActionsProvider>
        </AppAccessGate>
      </SkyAppShell>
    </OrganizationIdProvider>
  );
}

/** The files of the upload under way, above whichever page is open. */
function UploadProgress() {
  const { upload } = useLibraryActions();
  return (
    <DocumentUploadProgress
      items={upload.items}
      isUploading={upload.isUploading}
      onClose={upload.clear}
    />
  );
}
