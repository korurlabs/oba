import { afterAll, afterEach, beforeEach, describe, expect, mock, test } from "bun:test";
import type { ReactNode } from "react";
import { NextIntlClientProvider } from "next-intl";
import { renderToStaticMarkup } from "react-dom/server";
import { readRuntimeConfig } from "@oba/shared/lib/runtime-config";
import { RuntimeConfigProvider } from "@oba/shared/providers/RuntimeConfigProvider";
import { cleanup, renderLive, type Screen } from "@oba/shared/testing/live-render";
import type { SkyMenuState } from "@oba/ui/sky/menu-state";
import type { SessionOrganizationState } from "@/lib/organization-id";
import en from "@/locales/en.json";

// The shell, the organization provider and the hook that reads it are real, so
// the bell shows which organization reaches the top bar. The shared frame
// prints only its top bar; the session and the current user are fixed values,
// and the parts of the header, the gate and the session sync are stand-ins.
let session: {
  data: SessionOrganizationState["session"];
  status: SessionOrganizationState["status"];
};
// Which organizations the profile menu is told to offer.
let offeredOrganizations: unknown;
// The menu state the shell hands the shared frame.
let frameMenuState: unknown;

const actualAuth = { ...(await import("next-auth/react")) };
const actualShell = { ...(await import("@oba/ui/sky/app-shell")) };
const actualNavigation = { ...(await import("@oba/shared/libs/i18n/navigation")) };
const actualMe = { ...(await import("@oba/shared/features/users/hooks/use-get-me")) };
const actualDarkMode = { ...(await import("@oba/shared/features/users/hooks/use-dark-mode")) };
const actualInbox = { ...(await import("@oba/shared/features/inbox")) };
const actualSwitcher = { ...(await import("@oba/shared/components/app-header/app-switcher")) };
const actualProfile = { ...(await import("@oba/shared/components/app-header/profile-dropdown")) };
const actualSync = { ...(await import("./account-session-sync")) };
const actualGate = { ...(await import("./organization-gate")) };

mock.module("next-auth/react", () => ({ ...actualAuth, useSession: () => session }));
mock.module("@oba/ui/sky/app-shell", () => ({
  ...actualShell,
  SkyAppShell: ({ actions, menuState }: { actions?: ReactNode; menuState?: unknown }) => {
    frameMenuState = menuState;
    return <header>{actions}</header>;
  },
}));
mock.module("@oba/shared/libs/i18n/navigation", () => ({
  ...actualNavigation,
  usePathname: () => "/",
}));
mock.module("@oba/shared/features/users/hooks/use-get-me", () => ({
  ...actualMe,
  useGetMe: () => ({ data: undefined }),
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
mock.module("./account-session-sync", () => ({ ...actualSync, AccountSessionSync: () => null }));
mock.module("./organization-gate", () => ({ ...actualGate, OrganizationGate: () => null }));

afterAll(() => {
  mock.module("next-auth/react", () => actualAuth);
  mock.module("@oba/ui/sky/app-shell", () => actualShell);
  mock.module("@oba/shared/libs/i18n/navigation", () => actualNavigation);
  mock.module("@oba/shared/features/users/hooks/use-get-me", () => actualMe);
  mock.module("@oba/shared/features/users/hooks/use-dark-mode", () => actualDarkMode);
  mock.module("@oba/shared/features/inbox", () => actualInbox);
  mock.module("@oba/shared/components/app-header/app-switcher", () => actualSwitcher);
  mock.module("@oba/shared/components/app-header/profile-dropdown", () => actualProfile);
  mock.module("./account-session-sync", () => actualSync);
  mock.module("./organization-gate", () => actualGate);
});

// The app name comes from the shared messages the real setup merges in.
const MESSAGES = { ...en, apps: { kalkan: { name: "Kalkan" } } };

const { KalkanAppShell } = await import("./kalkan-app-shell");

function shell(organizationId: string | null, menuState?: SkyMenuState) {
  return (
    <RuntimeConfigProvider config={readRuntimeConfig()}>
      <NextIntlClientProvider locale="en" messages={MESSAGES} timeZone="UTC">
        <KalkanAppShell organizationId={organizationId} menuState={menuState}>
          <p>the page</p>
        </KalkanAppShell>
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

describe("KalkanAppShell menu", () => {
  test("starts as the server read it", () => {
    renderToStaticMarkup(shell("org-server", { open: true, width: 320 }));
    expect(frameMenuState).toEqual({ open: true, width: 320 });
  });
});

describe("KalkanAppShell profile menu", () => {
  test("offers the organizations that grant the app", () => {
    renderToStaticMarkup(shell("org-server"));
    expect(offeredOrganizations).toEqual({ app: "KALKAN" });
  });
});

describe("KalkanAppShell notification bell", () => {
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

  test("sits directly before the app switcher", () => {
    expect(renderToStaticMarkup(shell("org-server"))).toContain(
      '<div data-bell="org-server"></div><div data-switcher="kalkan"></div>'
    );
  });

  // React leaves out an attribute that is null, so the stand-in shows no id.
  const withoutId = '<header><div></div><div data-switcher="kalkan"></div></header>';

  test("gets no id while the session loads and the server knew no organization", () => {
    expect(renderToStaticMarkup(shell(null))).toBe(withoutId);
  });

  test("gets no id once the session holds no organization, whatever the server rendered with", () => {
    session = { data: { user: { defaultOrganizationId: null } }, status: "authenticated" };
    expect(renderToStaticMarkup(shell("org-server"))).toBe(withoutId);
  });
});
