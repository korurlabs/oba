import { afterAll, afterEach, beforeEach, describe, expect, mock, test } from "bun:test";
import type { ReactNode } from "react";
import { NextIntlClientProvider } from "next-intl";
import { renderToStaticMarkup } from "react-dom/server";
import { readRuntimeConfig } from "@oba/shared/lib/runtime-config";
import { RuntimeConfigProvider } from "@oba/shared/providers/RuntimeConfigProvider";
import type { SessionOrganizationState } from "@oba/shared/features/organizations/lib/organization-id";
import { cleanup, renderLive, type Screen } from "@oba/shared/testing/live-render";
import en from "@/locales/en.json";

// The shell, the organization provider and the hook that reads it are real, so
// the bell shows which organization reaches the top bar. The session is a fixed
// value; the menu, the search, its width, the app switcher, the profile menu, the gate
// and the session sync are stand-ins.
let session: {
  data: SessionOrganizationState["session"];
  status: SessionOrganizationState["status"];
};
// Which organizations the profile menu is told to offer.
let offeredOrganizations: unknown;

const actualAuth = { ...(await import("next-auth/react")) };
const actualNavigation = { ...(await import("@oba/shared/libs/i18n/navigation")) };
const actualDarkMode = { ...(await import("@oba/shared/features/users/hooks/use-dark-mode")) };
const actualInbox = { ...(await import("@oba/shared/features/inbox")) };
const actualSwitcher = { ...(await import("@oba/shared/components/app-header/app-switcher")) };
const actualProfile = { ...(await import("@oba/shared/components/app-header/profile-dropdown")) };
const actualMenu = { ...(await import("@/features/mail/components/mail-menu")) };
const actualSearch = { ...(await import("@/features/mail/components/mail-search")) };
const actualWidth = { ...(await import("@oba/ui/sky/sidebar-width")) };
const actualSync = { ...(await import("./account-session-sync")) };
const actualGate = { ...(await import("./organization-gate")) };

mock.module("next-auth/react", () => ({ ...actualAuth, useSession: () => session }));
mock.module("@oba/shared/libs/i18n/navigation", () => ({
  ...actualNavigation,
  usePathname: () => "/",
}));
mock.module("@oba/shared/features/users/hooks/use-dark-mode", () => ({
  ...actualDarkMode,
  useDarkMode: () => ({ isDark: false, onChange: async () => undefined }),
}));
mock.module("@oba/shared/features/inbox", () => ({
  ...actualInbox,
  InboxBell: ({ organizationId }: { organizationId: string | null }) => (
    <div data-bell={organizationId} />
  ),
}));
mock.module("@oba/shared/components/app-header/app-switcher", () => ({
  ...actualSwitcher,
  AppSwitcher: ({ currentAppId }: { currentAppId: string }) => <div data-switcher={currentAppId} />,
}));
mock.module("@oba/shared/components/app-header/profile-dropdown", () => ({
  ...actualProfile,
  ProfileDropdown: ({ organizations }: { organizations?: unknown }) => {
    offeredOrganizations = organizations;
    return null;
  },
}));
mock.module("@/features/mail/components/mail-menu", () => ({
  ...actualMenu,
  MailMenu: () => null,
}));
mock.module("@/features/mail/components/mail-search", () => ({
  ...actualSearch,
  MailSearch: () => null,
}));
// The drag to widen the menu waits for a paint, which the live render does not have.
mock.module("@oba/ui/sky/sidebar-width", () => ({
  ...actualWidth,
  SidebarWidthProvider: ({ children }: { children: ReactNode }) => children,
  SidebarResizeHandle: () => null,
  useSidebarWidthContext: () => ({ providerStyle: undefined, providerClassName: undefined }),
}));
mock.module("./account-session-sync", () => ({ ...actualSync, AccountSessionSync: () => null }));
mock.module("./organization-gate", () => ({ ...actualGate, OrganizationGate: () => null }));

afterAll(() => {
  mock.module("next-auth/react", () => actualAuth);
  mock.module("@oba/shared/libs/i18n/navigation", () => actualNavigation);
  mock.module("@oba/shared/features/users/hooks/use-dark-mode", () => actualDarkMode);
  mock.module("@oba/shared/features/inbox", () => actualInbox);
  mock.module("@oba/shared/components/app-header/app-switcher", () => actualSwitcher);
  mock.module("@oba/shared/components/app-header/profile-dropdown", () => actualProfile);
  mock.module("@/features/mail/components/mail-menu", () => actualMenu);
  mock.module("@/features/mail/components/mail-search", () => actualSearch);
  mock.module("@oba/ui/sky/sidebar-width", () => actualWidth);
  mock.module("./account-session-sync", () => actualSync);
  mock.module("./organization-gate", () => actualGate);
});

// The app name comes from the shared messages the real setup merges in.
const MESSAGES = { ...en, apps: { mail: { name: "Mail" } } };

const { MailAppShell } = await import("./app-shell");

function shell(organizationId: string | null) {
  return (
    <RuntimeConfigProvider config={readRuntimeConfig()}>
      <NextIntlClientProvider locale="en" messages={MESSAGES} timeZone="UTC">
        <MailAppShell organizationId={organizationId}>
          <p>the page</p>
        </MailAppShell>
      </NextIntlClientProvider>
    </RuntimeConfigProvider>
  );
}

const bells = (screen: Screen, organizationId: string) =>
  screen.byAttribute("data-bell", organizationId);

beforeEach(() => {
  session = { data: null, status: "loading" };
});

afterEach(cleanup);

describe("MailAppShell notification bell", () => {
  test("takes the organization the server rendered with while the session loads, then the session's", async () => {
    const screen = await renderLive(shell("org-server"));
    expect(bells(screen, "org-server")).toHaveLength(1);

    session = {
      data: { user: { defaultOrganizationId: "org-session" } },
      status: "authenticated",
    };
    await screen.rerender(shell("org-server"));
    expect(bells(screen, "org-session")).toHaveLength(1);
    expect(bells(screen, "org-server")).toHaveLength(0);
  });

  test("gets no id once the session holds no organization, whatever the server rendered with", () => {
    session = { data: { user: { defaultOrganizationId: null } }, status: "authenticated" };
    const markup = renderToStaticMarkup(shell("org-server"));
    // React leaves out an attribute that is null, so the stand-in shows no id.
    expect(markup).not.toContain("data-bell=");
    expect(markup).toContain("<div></div>");
  });

  test("offers the organizations that grant the app", () => {
    renderToStaticMarkup(shell("org-server"));
    expect(offeredOrganizations).toEqual({ app: "MAIL" });
  });

  test("sits directly before the app switcher", () => {
    expect(renderToStaticMarkup(shell("org-server"))).toContain(
      '<div data-bell="org-server"></div><div data-switcher="mail"></div>'
    );
  });
});
