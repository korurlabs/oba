import { afterAll, beforeEach, describe, expect, mock, test } from "bun:test";
import type { ReactNode } from "react";
import { renderToStaticMarkup } from "react-dom/server";
import { NextIntlClientProvider } from "next-intl";
import { ACCOUNT_LINKS } from "@oba/shared/constants/apps";
import shared from "@oba/shared/locales/en.json";
import en from "@/locales/en.json";

// The router, the user, the header widgets, the menu, the gate and the
// session side effects are stand-ins that record how the shell wires them.
// The shell, the sky frame (top bar, menu panel, foot), the width provider,
// the resize handle and the messages are real.
type Role = "OWNER" | "MEMBER";

let pathname: string;
let role: Role;

const actualMe = { ...(await import("@oba/shared/features/users/hooks/use-get-me")) };
const actualNavigation = { ...(await import("@oba/shared/libs/i18n/navigation")) };
const actualSelector = {
  ...(await import("@oba/shared/components/app-header/organization-selector")),
};
const actualSwitcher = { ...(await import("@oba/shared/components/app-header/app-switcher")) };
const actualProfile = { ...(await import("@oba/shared/components/app-header/profile-dropdown")) };
const actualLanguage = { ...(await import("@oba/shared/components/language-switcher")) };
const actualMenu = { ...(await import("./kazan-menu")) };
const actualDarkMode = { ...(await import("@oba/shared/features/users/hooks/use-dark-mode")) };
const actualGate = { ...(await import("./app-access-gate")) };
const actualSync = { ...(await import("./account-session-sync")) };
const actualTitle = { ...(await import("./chat-unread-title")) };
const actualBubble = { ...(await import("@/features/chat/components/direct/chat-direct-bubble")) };
const actualToolbar = {
  ...(await import("@/features/chat/components/direct/chat-direct-toolbar-button")),
};
const actualWatcher = {
  ...(await import("@/features/incidents/components/incident-alert-watcher")),
};
const actualInbox = { ...(await import("@oba/shared/features/inbox")) };
const actualOrganizationId = {
  ...(await import("@oba/shared/features/organizations/hooks/use-organization-id")),
};
const actualInboxSync = { ...(await import("@/features/inbox/components/inbox-realtime-sync")) };

mock.module("@oba/shared/features/users/hooks/use-get-me", () => ({
  ...actualMe,
  useGetMe: () => ({
    data: { data: { organizations: [{ id: "org-1", role, organizationStatus: "ACTIVE" }] } },
  }),
}));
mock.module("@oba/shared/libs/i18n/navigation", () => ({
  ...actualNavigation,
  usePathname: () => pathname,
  // The menu links prefetch on hover through the router, which a test renders without.
  useRouter: () => ({ prefetch: () => undefined, push: () => undefined, replace: () => undefined }),
  Link: ({ href, children, ...rest }: { href: string; children?: ReactNode }) => (
    <a href={href} {...rest}>
      {children}
    </a>
  ),
}));
mock.module("@oba/shared/components/app-header/organization-selector", () => ({
  ...actualSelector,
  OrganizationSelector: ({ app }: { app?: string }) => <div data-selector={app} />,
}));
mock.module("@oba/shared/components/app-header/app-switcher", () => ({
  ...actualSwitcher,
  AppSwitcher: ({ currentAppId }: { currentAppId?: string }) => (
    <div data-switcher={currentAppId} />
  ),
}));
mock.module("@oba/shared/components/app-header/profile-dropdown", () => ({
  ...actualProfile,
  ProfileDropdown: ({
    profileHref,
    darkMode,
    extraMenuContent,
  }: {
    profileHref?: string;
    darkMode?: { isDark: boolean };
    extraMenuContent?: ReactNode;
  }) => (
    <div
      data-profile-menu=""
      data-profile-href={profileHref}
      data-dark-mode={darkMode ? String(darkMode.isDark) : undefined}
    >
      {extraMenuContent}
    </div>
  ),
}));
mock.module("@oba/shared/components/language-switcher", () => ({
  ...actualLanguage,
  LanguageSwitcherSubMenu: () => <div data-language="" />,
}));
mock.module("./kazan-menu", () => ({ ...actualMenu, KazanMenu: () => <div data-menu="" /> }));
mock.module("@oba/shared/features/users/hooks/use-dark-mode", () => ({
  ...actualDarkMode,
  useDarkMode: () => ({ isDark: true, onChange: async () => undefined }),
}));
mock.module("./app-access-gate", () => ({
  ...actualGate,
  AppAccessGate: ({ children }: { children?: ReactNode }) => <div data-gate="">{children}</div>,
}));
mock.module("./account-session-sync", () => ({
  ...actualSync,
  AccountSessionSync: () => <i data-effect="session-sync" />,
}));
mock.module("./chat-unread-title", () => ({
  ...actualTitle,
  ChatUnreadTitle: () => <i data-effect="unread-title" />,
}));
mock.module("@/features/chat/components/direct/chat-direct-bubble", () => ({
  ...actualBubble,
  ChatDirectBubble: () => <i data-effect="direct-bubble" />,
}));
mock.module("@/features/chat/components/direct/chat-direct-toolbar-button", () => ({
  ...actualToolbar,
  ChatDirectToolbarButton: () => <i data-effect="direct-toolbar" />,
}));
mock.module("@/features/incidents/components/incident-alert-watcher", () => ({
  ...actualWatcher,
  IncidentAlertWatcher: () => <i data-effect="incident-alert" />,
}));
mock.module("@oba/shared/features/inbox", () => ({
  ...actualInbox,
  InboxBell: ({ organizationId }: { organizationId: string | null }) => (
    <div data-bell={organizationId} />
  ),
}));
// The real hook reads the session, which a test renders without.
mock.module("@oba/shared/features/organizations/hooks/use-organization-id", () => ({
  ...actualOrganizationId,
  useOrganizationId: () => "org-1",
}));
mock.module("@/features/inbox/components/inbox-realtime-sync", () => ({
  ...actualInboxSync,
  InboxRealtimeSync: () => <i data-effect="inbox-sync" />,
}));

afterAll(() => {
  mock.module("@oba/shared/features/users/hooks/use-get-me", () => actualMe);
  mock.module("@oba/shared/libs/i18n/navigation", () => actualNavigation);
  mock.module("@oba/shared/components/app-header/organization-selector", () => actualSelector);
  mock.module("@oba/shared/components/app-header/app-switcher", () => actualSwitcher);
  mock.module("@oba/shared/components/app-header/profile-dropdown", () => actualProfile);
  mock.module("@oba/shared/components/language-switcher", () => actualLanguage);
  mock.module("./kazan-menu", () => actualMenu);
  mock.module("@oba/shared/features/users/hooks/use-dark-mode", () => actualDarkMode);
  mock.module("./app-access-gate", () => actualGate);
  mock.module("./account-session-sync", () => actualSync);
  mock.module("./chat-unread-title", () => actualTitle);
  mock.module("@/features/chat/components/direct/chat-direct-bubble", () => actualBubble);
  mock.module("@/features/chat/components/direct/chat-direct-toolbar-button", () => actualToolbar);
  mock.module("@/features/incidents/components/incident-alert-watcher", () => actualWatcher);
  mock.module("@oba/shared/features/inbox", () => actualInbox);
  mock.module(
    "@oba/shared/features/organizations/hooks/use-organization-id",
    () => actualOrganizationId
  );
  mock.module("@/features/inbox/components/inbox-realtime-sync", () => actualInboxSync);
});

const { KazanAppShell } = await import("./kazan-app-shell");

const messages = { ...shared, ...en };

function markup(): string {
  return renderToStaticMarkup(
    <NextIntlClientProvider locale="en" messages={messages} timeZone="UTC">
      <KazanAppShell>
        <p data-page="">the page</p>
      </KazanAppShell>
    </NextIntlClientProvider>
  );
}

/** The part of the markup from the first occurrence of `from` to the first `to` after it. */
function between(html: string, from: string, to: string): string {
  const start = html.indexOf(from);
  expect(start).toBeGreaterThan(-1);
  return html.slice(start, html.indexOf(to, start));
}

const footerOf = (html: string): string => html.slice(html.indexOf('data-sidebar="footer"'));

beforeEach(() => {
  pathname = "/home";
  role = "MEMBER";
});

describe("KazanAppShell top bar", () => {
  test("links the wordmark to /home with the app name", () => {
    const header = between(markup(), "<header", "</header>");
    expect(header).toContain('href="/home"');
    expect(header).toContain('aria-label="Operate"');
  });

  test("shows the menu toggle below 768px, where the menu is a sheet, not at Kazan's 744px md", () => {
    const html = markup();
    const at = html.indexOf('data-sidebar="trigger"');
    expect(at).toBeGreaterThan(-1);
    const toggle = html.slice(html.lastIndexOf("<button", at), html.indexOf(">", at));
    expect(toggle).toContain('data-slot="sidebar-trigger"');
    expect(toggle).toContain("min-[768px]:hidden");
    expect(toggle).not.toMatch(/[" ]md:hidden/);
  });

  test("holds the selector for Kazan, the bell of the organization in use, the switcher marking Kazan and the profile menu, in order", () => {
    const header = between(markup(), "<header", "</header>");
    const selector = header.indexOf('data-selector="KAZAN"');
    const bell = header.indexOf('data-bell="org-1"');
    const switcher = header.indexOf('data-switcher="kazan"');
    const profile = header.indexOf("data-profile-menu");
    expect(selector).toBeGreaterThan(-1);
    expect(bell).toBeGreaterThan(selector);
    expect(switcher).toBeGreaterThan(bell);
    expect(profile).toBeGreaterThan(switcher);
    expect(header).toContain('<div data-bell="org-1"></div><div data-switcher="kazan"></div>');
  });

  test("points the profile menu's Profile at the account app, and the menu has no Settings link", () => {
    const menu = markup().match(/<div data-profile-menu=""[^>]*>/)?.[0];
    expect(menu).toContain(`data-profile-href="${ACCOUNT_LINKS.profile}"`);
    expect(menu).not.toContain("settings");
  });

  test("offers the language submenu to everyone", () => {
    expect(markup()).toContain("data-language");
  });

  test("gives the profile menu a working Dark mode switch with the theme in use", () => {
    const menu = markup().match(/<div data-profile-menu=""[^>]*>/)?.[0];
    expect(menu).toContain('data-dark-mode="true"');
  });

  test("has no Organizations row, not even for an owner", () => {
    role = "OWNER";
    const menu = between(markup(), "data-profile-menu", "</header>");
    expect(menu).not.toContain("Organizations");
    expect(menu).not.toContain("ulak");
  });
});

describe("KazanAppShell menu panel", () => {
  test("shows the Kazan menu and only Settings in the foot", () => {
    const html = markup();
    expect(html).toContain("data-menu");
    const footer = footerOf(html);
    expect(footer).toContain(`<span>${en.sidebar.settings}</span>`);
    expect(footer).toContain('href="/settings/columns"');
    expect(footer).not.toContain(en.sidebar.downloads);
    expect(html).not.toContain("/settings/cli");
    expect(footer.match(/data-sidebar="menu-item"/g)).toHaveLength(1);
  });

  test("marks Settings on /settings/alerts, whose path is not its href", () => {
    pathname = "/settings/alerts";
    const footer = footerOf(markup());
    expect(footer).toContain('data-active="true"');
  });

  test("leaves Settings unmarked on a page outside the settings", () => {
    pathname = "/home";
    const footer = footerOf(markup());
    expect(footer).not.toContain('data-active="true"');
  });

  test("does not mark Settings on a path that only starts with the same letters", () => {
    pathname = "/settingsfoo";
    const footer = footerOf(markup());
    expect(footer).not.toContain('data-active="true"');
  });

  test("draws the resize edge in place of the rail", () => {
    const html = markup();
    const edge = between(html, 'role="separator"', ">");
    expect(edge).toContain(`aria-label="${messages.common.resizeMenu}"`);
    expect(edge).toContain('aria-orientation="vertical"');
    expect(edge).toContain('aria-valuenow="236"');
    expect(edge).toContain('tabindex="0"');
    // The rail primitive is a button with the same data attribute; only the handle is left.
    expect(html).not.toContain('<button data-sidebar="rail"');
  });

  test("gives the panel the stored-width variable, 236 by default", () => {
    expect(between(markup(), 'data-slot="sidebar-wrapper"', ">")).toContain(
      "--sidebar-width:236px"
    );
  });
});

describe("KazanAppShell page area", () => {
  test("fills the space beside the menu, with no centred column", () => {
    const html = markup();
    expect(html).not.toContain("max-w-7xl");
    expect(html).toContain("min-h-0 flex-1 overflow-auto");
  });

  test("puts the page inside the access gate", () => {
    const html = markup();
    expect(html.indexOf("data-gate")).toBeLessThan(html.indexOf("data-page"));
  });

  test("mounts the session effects outside the gate, so every page runs them", () => {
    const html = markup();
    const gate = html.indexOf("data-gate");
    for (const effect of ["session-sync", "incident-alert", "unread-title", "inbox-sync"]) {
      const at = html.indexOf(`data-effect="${effect}"`);
      expect(at).toBeGreaterThan(-1);
      expect(at).toBeLessThan(gate);
    }
  });
});
