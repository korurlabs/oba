import { afterAll, beforeEach, describe, expect, mock, test } from "bun:test";
import type { ReactNode } from "react";
import { renderToStaticMarkup } from "react-dom/server";
import type { SkyMenuState } from "@oba/ui/sky/menu-state";
import type { OrganizationSwitchOptions } from "@oba/shared/features/organizations/hooks/use-organization-switch";

// The header's real part is Skills' shell. The identity, the session and the
// theme are fixed values or recorders; the profile menu, notification bell and
// app switcher are stand-ins that show only what the shell hands them, and the
// profile menu keeps the organizations it is given.
type Membership = { organizationId: string; name: string };

let memberships: Membership[];
let offered: OrganizationSwitchOptions | undefined;
const switched: string[] = [];
let storedThemeCalls = 0;

const actualIntl = { ...(await import("next-intl")) };
const actualAuthReact = { ...(await import("next-auth/react")) };
const actualNavigation = { ...(await import("@oba/shared/libs/i18n/navigation")) };
const actualSwitcher = { ...(await import("@oba/shared/components/app-header/app-switcher")) };
const actualProfile = { ...(await import("@oba/shared/components/app-header/profile-dropdown")) };
const actualInbox = { ...(await import("@oba/shared/features/inbox")) };
const actualDarkMode = { ...(await import("@oba/shared/features/users/hooks/use-dark-mode")) };
const actualStoredTheme = { ...(await import("@/hooks/use-stored-theme")) };
const actualNext = { ...(await import("next/navigation")) };
const actualMenu = { ...(await import("@oba/ui/components/dropdown-menu")) };
const actualIdentity = { ...(await import("@/lib/identity/identity-context")) };
const actualChange = { ...(await import("@/features/versions/components/change-control")) };
const actualOpen = { ...(await import("@/features/versions/components/open-change")) };

mock.module("next/navigation", () => ({ ...actualNext, usePathname: () => "/" }));
// An item draws only inside an open menu; the stand-in renders its child link.
mock.module("@oba/ui/components/dropdown-menu", () => ({
  ...actualMenu,
  DropdownMenuItem: ({ children }: { children?: ReactNode }) => <>{children}</>,
}));
mock.module("next-intl", () => ({
  ...actualIntl,
  useTranslations: () => (key: string) => key,
}));
mock.module("next-auth/react", () => ({
  ...actualAuthReact,
  useSession: () => ({ data: null, status: "authenticated", update: async () => null }),
}));
mock.module("@oba/shared/libs/i18n/navigation", () => ({
  ...actualNavigation,
  usePathname: () => "/",
  useRouter: () => ({ push: () => undefined }),
}));
mock.module("@oba/shared/components/app-header/app-switcher", () => ({
  ...actualSwitcher,
  AppSwitcher: ({ currentAppId }: { currentAppId: string }) => <div data-switcher={currentAppId} />,
}));
mock.module("@oba/shared/features/inbox", () => ({
  ...actualInbox,
  InboxBell: ({ organizationId }: { organizationId: string | null }) => (
    <div data-bell={organizationId} />
  ),
}));
// The real dropdown draws its content only once open; the stand-in draws the
// extra content in place and the Dark mode switch's state as an attribute, so
// the test sees what the shell passes.
mock.module("@oba/shared/components/app-header/profile-dropdown", () => ({
  ...actualProfile,
  ProfileDropdown: (props: {
    extraMenuContent?: ReactNode;
    darkMode?: { isDark: boolean };
    organizations?: OrganizationSwitchOptions;
  }) => {
    offered = props.organizations;
    return (
      <div
        data-profile=""
        data-dark-mode={props.darkMode ? String(props.darkMode.isDark) : undefined}
      >
        {props.extraMenuContent}
      </div>
    );
  },
}));
mock.module("@oba/shared/features/users/hooks/use-dark-mode", () => ({
  ...actualDarkMode,
  useDarkMode: () => ({ isDark: true, onChange: async () => undefined }),
}));
mock.module("@/hooks/use-stored-theme", () => ({
  ...actualStoredTheme,
  useStoredTheme: () => {
    storedThemeCalls += 1;
  },
}));
mock.module("@/lib/identity/identity-context", () => ({
  ...actualIdentity,
  useIdentity: () => ({
    me: { id: "u-1", memberships },
    organization: { organizationId: "org-1" },
    switchOrganization: (organizationId: string) => {
      switched.push(organizationId);
    },
  }),
}));
mock.module("@/features/versions/components/change-control", () => ({
  ...actualChange,
  ChangeControl: () => null,
}));
mock.module("@/features/versions/components/open-change", () => ({
  ...actualOpen,
  OpenChangeProvider: ({ children }: { children?: ReactNode }) => <>{children}</>,
  ChangeModeFrame: () => null,
}));

afterAll(() => {
  mock.module("next/navigation", () => actualNext);
  mock.module("@oba/ui/components/dropdown-menu", () => actualMenu);
  mock.module("next-intl", () => actualIntl);
  mock.module("next-auth/react", () => actualAuthReact);
  mock.module("@oba/shared/libs/i18n/navigation", () => actualNavigation);
  mock.module("@oba/shared/components/app-header/app-switcher", () => actualSwitcher);
  mock.module("@oba/shared/components/app-header/profile-dropdown", () => actualProfile);
  mock.module("@oba/shared/features/inbox", () => actualInbox);
  mock.module("@oba/shared/features/users/hooks/use-dark-mode", () => actualDarkMode);
  mock.module("@/hooks/use-stored-theme", () => actualStoredTheme);
  mock.module("@/lib/identity/identity-context", () => actualIdentity);
  mock.module("@/features/versions/components/change-control", () => actualChange);
  mock.module("@/features/versions/components/open-change", () => actualOpen);
});

const { AppShell } = await import("./app-shell");

function render(menuState?: SkyMenuState): string {
  return renderToStaticMarkup(
    <AppShell menuState={menuState}>
      <p>page</p>
    </AppShell>
  );
}

beforeEach(() => {
  memberships = [
    { organizationId: "org-1", name: "Korur" },
    { organizationId: "org-2", name: "Tayga" },
  ];
  offered = undefined;
  storedThemeCalls = 0;
  switched.length = 0;
});

describe("Skills menu", () => {
  test("starts at the width the server read", () => {
    expect(render({ open: true, width: 320 })).toContain("--sidebar-width:320px");
  });
});

describe("Skills header", () => {
  test("the profile menu offers the memberships, with the organization in use as the current one", () => {
    render();
    expect(offered?.controlled?.organizationId).toBe("org-1");
    expect(offered?.controlled?.organizations).toEqual([
      { id: "org-1", name: "Korur" },
      { id: "org-2", name: "Tayga" },
    ]);
  });

  test("a switch in the profile menu switches Skills to that organization", () => {
    render();
    offered?.controlled?.onSwitch("org-2");
    expect(switched).toEqual(["org-2"]);
  });

  test("the bell of the organization in use sits directly before the app switcher", () => {
    expect(render()).toContain('<div data-bell="org-1"></div><div data-switcher="skills"></div>');
  });

  test("the profile menu gets no extra item, such as an Organization item", () => {
    const html = render();
    expect(html).toContain('<div data-profile="" data-dark-mode="true"></div>');
    expect(html).not.toContain("Organization</span>");
  });

  test("the account menu gets the Dark mode switch and the page takes the stored theme", () => {
    const html = render();
    expect(html).toContain('data-dark-mode="true"');
    expect(storedThemeCalls).toBe(1);
  });

  test("Changes sits at the foot of the menu, Repositories in it, and the page is shown", () => {
    const html = render();
    expect(html).toContain("<p>page</p>");
    expect(html).toContain('href="/changes"');
    expect(html).toContain('href="/repositories"');
    expect(html).not.toContain('href="/settings"');
    expect(html).not.toContain('href="/allowlist"');
  });
});
