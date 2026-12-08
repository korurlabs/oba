import { afterAll, afterEach, beforeEach, describe, expect, mock, test } from "bun:test";
import type { ReactNode } from "react";
import { NextIntlClientProvider } from "next-intl";
import sharedEn from "@oba/shared/locales/en.json";
import { ApiError } from "@oba/shared/api/axios";
import { cleanup, renderLive, type Screen } from "@oba/shared/testing/live-render";
import appEn from "@/locales/en.json";

// The grants query, the viewer's Kazan access and the Kazan settings query are
// stand-ins the test sets. The cards, their badges, the summary and the
// messages are real.
interface Grant {
  id: string;
  app: string;
}
interface Query {
  data?: unknown;
  isLoading?: boolean;
  isPending?: boolean;
  isError?: boolean;
  error?: unknown;
}

let grants: Query;
let canOpenKazan: boolean;
let settings: Query;
let settingsRequested: boolean[];
let grantsRefetches: number;
let settingsRefetches: number;
let compliance: Query;
let complianceRequested: boolean[];
let complianceRefetches: number;

const actualGrants = { ...(await import("@/features/organizations/hooks/use-app-access")) };
const actualCanOpen = { ...(await import("../hooks/use-can-open-app")) };
const actualSettings = { ...(await import("../hooks/use-kazan-settings")) };
const actualNavigation = { ...(await import("@oba/shared/libs/i18n/navigation")) };

mock.module("@/features/organizations/hooks/use-app-access", () => ({
  ...actualGrants,
  useAppGrants: () => ({ ...grants, refetch: () => void (grantsRefetches += 1) }),
}));
mock.module("../hooks/use-can-open-app", () => ({
  ...actualCanOpen,
  useCanOpenApp: () => canOpenKazan,
}));
mock.module("../hooks/use-kazan-settings", () => ({
  ...actualSettings,
  useKazanSettings: (_organizationId: string, canOpen: boolean) => {
    settingsRequested.push(canOpen);
    return {
      isPending: false,
      isLoading: false,
      ...settings,
      refetch: () => void (settingsRefetches += 1),
    };
  },
  useComplianceSettings: (_organizationId: string, canOpen: boolean) => {
    complianceRequested.push(canOpen);
    return {
      isPending: false,
      isLoading: false,
      ...compliance,
      refetch: () => void (complianceRefetches += 1),
    };
  },
}));
mock.module("@oba/shared/libs/i18n/navigation", () => ({
  ...actualNavigation,
  Link: ({ href, children, ...rest }: { href: string; children?: ReactNode }) => (
    <a href={href} {...rest}>
      {children}
    </a>
  ),
}));

afterAll(() => {
  mock.module("@/features/organizations/hooks/use-app-access", () => actualGrants);
  mock.module("../hooks/use-can-open-app", () => actualCanOpen);
  mock.module("../hooks/use-kazan-settings", () => actualSettings);
  mock.module("@oba/shared/libs/i18n/navigation", () => actualNavigation);
});

const { AppSettingsOverview } = await import("./app-settings-overview");

const messages = { ...sharedEn, ...appEn };
const overview = appEn.appSettings.overview;
const texts = appEn.appSettings;

function loadedGrants(list: Grant[]): Query {
  return { data: { data: list }, isLoading: false, isError: false };
}

function show(): Promise<Screen> {
  return renderLive(
    <NextIntlClientProvider locale="en" messages={messages} timeZone="UTC">
      <AppSettingsOverview organizationId="org-1" />
    </NextIntlClientProvider>
  );
}

beforeEach(() => {
  grants = loadedGrants([]);
  canOpenKazan = true;
  settings = { data: { data: { vulnerabilityKeyPrefix: "KSE" } }, isError: false };
  settingsRequested = [];
  grantsRefetches = 0;
  settingsRefetches = 0;
  compliance = {
    data: { data: { controlKeyPrefix: "CTL", policyKeyPrefix: "POL" } },
    isError: false,
  };
  complianceRequested = [];
  complianceRefetches = 0;
});

afterEach(cleanup);

describe("AppSettingsOverview", () => {
  test("lists the four grantable apps in catalogue order", async () => {
    const screen = await show();
    const text = screen.text();
    const positions = ["Kazan", "Kaya", "Kalkan", "Otak"].map((name) => text.indexOf(name));
    expect(positions.every((position) => position > -1)).toBe(true);
    expect([...positions].sort((a, b) => a - b)).toEqual(positions);
    expect(screen.byTag("h2")).toHaveLength(4);
  });

  test("marks an app Granted with its grant count, and one without grants Not granted", async () => {
    grants = loadedGrants([
      { id: "g1", app: "KAZAN" },
      { id: "g2", app: "KAZAN" },
      { id: "g3", app: "KAYA" },
    ]);
    const screen = await show();
    const text = screen.text();
    expect(text.match(/Granted(?! through)/g)).toHaveLength(2);
    expect(text).toContain("Granted through 2 grants.");
    expect(text).toContain("Granted through 1 grant.");
    expect(text.match(/Not granted(?! to)/g)).toHaveLength(2);
  });

  test("a Not granted card says only owners can open it and links to /access", async () => {
    grants = loadedGrants([{ id: "g1", app: "KAZAN" }]);
    const screen = await show();
    expect(screen.text()).toContain(overview.ownersOnly);
    const links = screen.byAttribute("href", "/access");
    expect(links.map((link) => link.text)).toContain(overview.grantAccess);
    // Kaya, Kalkan and Otak are not granted: one link each.
    expect(links.filter((link) => link.text === overview.grantAccess)).toHaveLength(3);
  });

  test("the Kazan summary shows both prefixes and a link to its settings", async () => {
    const screen = await show();
    expect(screen.text()).toContain(`${texts.kazan.vulnerabilityKeyPrefix}: KSE`);
    expect(screen.text()).toContain(`${texts.kazan.controlKeyPrefix}: CTL`);
    expect(screen.text()).toContain(`${texts.kazan.policyKeyPrefix}: POL`);
    const link = screen.byAttribute("href", "/settings/apps/kazan")[0];
    expect(link?.text).toBe(overview.openSettings);
  });

  test("Kaya, Kalkan and Otak show No settings yet.", async () => {
    const screen = await show();
    expect(screen.text().match(/No settings yet\./g)).toHaveLength(3);
  });

  test("shows the loading outline while the grants load", async () => {
    grants = { isLoading: true };
    const screen = await show();
    expect(screen.byAttribute("aria-label", overview.loading)).toHaveLength(1);
    expect(screen.byTag("h2")).toHaveLength(0);
  });

  test("shows the load error with a retry when the grants fail", async () => {
    grants = { isLoading: false, isError: true };
    const screen = await show();
    expect(screen.text()).toContain(appEn.errors.somethingWentWrong);
    expect(screen.byTag("h2")).toHaveLength(0);
    await screen.byText(appEn.errors.tryAgain)?.click();
    expect(grantsRefetches).toBe(1);
  });

  test("a Kazan load error stays on its card, with Try again, and the other cards remain", async () => {
    settings = { data: undefined, isError: true, error: new ApiError("down", { status: 500 }) };
    const screen = await show();
    expect(screen.byTag("h2")).toHaveLength(4);
    expect(screen.text()).toContain(texts.loadError);
    expect(screen.text().match(/No settings yet\./g)).toHaveLength(3);
    await screen.byText(texts.retry)?.click();
    expect(settingsRefetches).toBe(1);
  });

  test("a compliance settings load error stays on the Kazan card and retries only that request", async () => {
    compliance = { data: undefined, isError: true, error: new ApiError("down", { status: 500 }) };
    const screen = await show();
    expect(screen.byTag("h2")).toHaveLength(4);
    expect(screen.text()).toContain(texts.loadError);
    await screen.byText(texts.retry)?.click();
    expect(complianceRefetches).toBe(1);
    expect(settingsRefetches).toBe(0);
  });

  test("shows the loading line in the Kazan card while the compliance settings load", async () => {
    compliance = { isPending: true };
    const screen = await show();
    expect(screen.text()).toContain(texts.loadingSettings);
    expect(screen.text()).not.toContain(`${texts.kazan.vulnerabilityKeyPrefix}: KSE`);
  });

  test("shows the loading line in the Kazan card while its settings load", async () => {
    settings = { isPending: true };
    const screen = await show();
    expect(screen.text()).toContain(texts.loadingSettings);
    expect(screen.byTag("h2")).toHaveLength(4);
  });

  test("a viewer without the Kazan app sees the no-access line and no settings request", async () => {
    canOpenKazan = false;
    const screen = await show();
    expect(screen.text()).toContain(texts.noAccess.description);
    expect(screen.byAttribute("href", "/settings/apps/kazan")).toHaveLength(0);
    expect(settingsRequested.every((enabled) => enabled === false)).toBe(true);
    expect(complianceRequested.every((enabled) => enabled === false)).toBe(true);
  });

  test("the no-access line has no second Grant access link on a Not granted Kazan card", async () => {
    canOpenKazan = false;
    grants = loadedGrants([]);
    const screen = await show();
    // One link on each of the four cards' own access lines, none from the summary.
    expect(screen.byAttribute("href", "/access")).toHaveLength(4);
  });

  test("the no-access line leads to Access on a granted Kazan card", async () => {
    canOpenKazan = false;
    grants = loadedGrants([{ id: "g1", app: "KAZAN" }]);
    const screen = await show();
    expect(screen.byAttribute("href", "/access")).toHaveLength(3 + 1);
  });

  test("an APP_SEC_001 answer shows the no-access line instead of an error", async () => {
    settings = {
      data: undefined,
      isError: true,
      error: new ApiError("denied", { status: 403, code: "APP_SEC_001" }),
    };
    const screen = await show();
    expect(screen.text()).toContain(texts.noAccess.description);
    expect(screen.text()).not.toContain(texts.loadError);
  });
});
