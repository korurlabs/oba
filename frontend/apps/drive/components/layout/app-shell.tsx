"use client";

import { forwardRef, type ReactNode } from "react";
import { useTranslations } from "next-intl";
import { AppLogo } from "@oba/shared/components/app-header/app-logo";
import { AppSwitcher } from "@oba/shared/components/app-header/app-switcher";
import { OrganizationSelector } from "@oba/shared/components/app-header/organization-selector";
import { ProfileDropdown } from "@oba/shared/components/app-header/profile-dropdown";
import { LanguageSwitcherSubMenu } from "@oba/shared/components/language-switcher";
import { ACCOUNT_LINKS } from "@oba/shared/constants/apps";
import { InboxBell } from "@oba/shared/features/inbox";
import { GrantedApp } from "@oba/shared/features/users/schema";
import { Link, usePathname } from "@oba/shared/libs/i18n/navigation";
import { useDarkMode } from "@oba/shared/features/users/hooks/use-dark-mode";
import { SkyTopBar, type SkyLinkProps } from "@oba/ui/sky/app-shell";
import { SidebarProvider } from "@oba/ui/sky/sidebar";
import {
  OrganizationIdProvider,
  useOrganizationId,
} from "@oba/shared/features/organizations/hooks/use-organization-id";
import { useDocumentFolders } from "@/features/document-folders/hooks/use-document-folders";
import { DocumentLibraryDnd } from "@/features/documents/components/document-library-dnd";
import { DocumentUploadProgress } from "@/features/documents/components/document-upload-progress";
import {
  LibraryActionsProvider,
  useLibraryActions,
} from "@/features/documents/components/library-actions";
import { SUPPORTED_LOCALES } from "@/lib/i18n/supported-locales";
import { AccountSessionSync } from "./account-session-sync";
import { AppAccessGate } from "./app-access-gate";
import { LibraryPanel } from "./library-panel";

/**
 * The top bar links through the locale-aware link, so a page keeps the
 * visitor's language.
 */
const LocaleLink = forwardRef<HTMLAnchorElement, SkyLinkProps>(function LocaleLink(
  { href, ...props },
  ref
) {
  return <Link ref={ref} href={href} {...props} />;
});

/**
 * The library, the templates and the page of a new document draw their header
 * edge to edge and scroll below it, and the office editor scrolls its own document, so
 * they take the whole area beside the panel.
 */
const FILL_PATH = /^\/(templates|documents(\/new|\/[^/]+\/edit)?)$/;

/** Whether the page at this locale-stripped path fills the shell instead of scrolling in it. */
export function fillsShell(pathname: string): boolean {
  return FILL_PATH.test(pathname);
}

/**
 * Page frame of every signed-in Drive page: the top bar across the window with
 * the organization selector (offering the organizations that grant Drive), the
 * notification bell, the app switcher and the account menu, the fixed left panel below it, and the
 * page beside the panel. The account session side effects run on every page,
 * and a user without an organization, or in one that does not grant Drive,
 * sees the gate instead of the panel and the page: neither has anything to
 * show there. `organizationId` is the default organization of the session the
 * server rendered with; see `useOrganizationId`.
 */
export function DriveAppShell({
  organizationId,
  children,
}: {
  organizationId: string | null;
  children: ReactNode;
}) {
  return (
    <OrganizationIdProvider organizationId={organizationId}>
      <SidebarProvider>
        {/* Behind the gate there is no panel, so the toggle that opens it is hidden too. */}
        <div className="flex h-svh w-full flex-col overflow-hidden not-has-data-library:[&_[data-sidebar=trigger]]:hidden">
          <DriveTopBar />
          <AccountSessionSync />
          <AppAccessGate>
            <LibraryActionsProvider>
              <LibraryDnd>
                <div data-library="" className="flex min-h-0 flex-1">
                  <LibraryPanel />
                  <DriveMain>{children}</DriveMain>
                </div>
              </LibraryDnd>
            </LibraryActionsProvider>
          </AppAccessGate>
        </div>
      </SidebarProvider>
    </OrganizationIdProvider>
  );
}

function DriveTopBar() {
  const t = useTranslations("sidebar");
  const tApps = useTranslations("apps");
  // Profile is a page of the account app; Drive owns only its own screens, so
  // the user menu sends it there. Read on render, because
  // the account origin arrives with the run-time config.
  const profileHref = ACCOUNT_LINKS.profile;
  const darkMode = useDarkMode();
  const organizationId = useOrganizationId();

  return (
    // The bar has its own surface and a hairline in place of the shared bar's border.
    <div className="relative z-20 shrink-0 [&>header]:border-b-0 [&>header]:bg-(--header) min-[768px]:[&>header]:px-5">
      <SkyTopBar
        logo={<AppLogo appId="drive" />}
        homeLabel={tApps("drive.name")}
        actions={
          <>
            <OrganizationSelector app={GrantedApp.DRIVE} />
            <InboxBell organizationId={organizationId} />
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
        linkComponent={LocaleLink}
      />
      <span
        aria-hidden="true"
        className="absolute inset-x-0 bottom-0 z-40 h-px bg-(image:--hairline)"
      />
    </div>
  );
}

/** One drag and drop for the panel and the page, so a file can be dropped on the folder tree. */
function LibraryDnd({ children }: { children: ReactNode }) {
  const folders = useDocumentFolders();
  return <DocumentLibraryDnd folders={folders.data?.data ?? []}>{children}</DocumentLibraryDnd>;
}

/** The page beside the panel, below the progress of an upload that is under way. */
function DriveMain({ children }: { children: ReactNode }) {
  // The i18n pathname has the locale stripped, so it compares with a plain path.
  const pathname = usePathname();
  const { upload } = useLibraryActions();
  return (
    <main className="flex min-w-0 flex-1 flex-col">
      <DocumentUploadProgress
        items={upload.items}
        isUploading={upload.isUploading}
        onClose={upload.clear}
      />
      {fillsShell(pathname) ? (
        <div className="flex min-h-0 flex-1 flex-col overflow-hidden">{children}</div>
      ) : (
        <div className="min-h-0 flex-1 overflow-auto p-4 sm:px-6">{children}</div>
      )}
    </main>
  );
}
