import { afterAll, afterEach, beforeEach, describe, expect, mock, test } from "bun:test";
import type { ReactNode } from "react";
import { NextIntlClientProvider } from "next-intl";
import sharedEn from "@oba/shared/locales/en.json";
import { ApiError } from "@oba/shared/api/axios";
import { cleanup, renderLive, type Screen } from "@oba/shared/testing/live-render";
import appEn from "@/locales/en.json";

// The grants query, the viewer's Kazan access and the key prefixes query are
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
let prefixes: Query;
let prefixesRequested: boolean[];
let grantsRefetches: number;
let prefixesRefetches: number;

const actualGrants = { ...(await import("@/features/organizations/hooks/use-app-access")) };
const actualCanOpen = { ...(await import("../hooks/use-can-open-app")) };
const actualPrefixes = { ...(await import("../hooks/use-key-prefixes")) };
const actualNavigation = { ...(await import("@oba/shared/libs/i18n/navigation")) };

mock.module("@/features/organizations/hooks/use-app-access", () => ({
  ...actualGrants,
  useAppGrants: () => ({ ...grants, refetch: () => void (grantsRefetches += 1) }),
}));
mock.module("../hooks/use-can-open-app", () => ({
  ...actualCanOpen,
  useCanOpenApp: () => canOpenKazan,
}));
mock.module("../hooks/use-key-prefixes", () => ({
  ...actualPrefixes,
  useKeyPrefixes: (_organizationId: string, enabled: boolean) => {
    prefixesRequested.push(enabled);
    return {
      isPending: false,
      isLoading: false,
      ...prefixes,
      refetch: () => void (prefixesRefetches += 1),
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
  mock.module("../hooks/use-key-prefixes", () => actualPrefixes);
  mock.module("@oba/shared/libs/i18n/navigation", () => actualNavigation);
});

const { AppSettingsOverview } = await import("./app-settings-overview");
const { RuntimeConfigProvider } = await import("@oba/shared/providers/RuntimeConfigProvider");

const messages = { ...sharedEn, ...appEn };
const overview = appEn.appSettings.overview;
const texts = appEn.appSettings;

function loadedGrants(list: Grant[]): Query {
  return { data: { data: list }, isLoading: false, isError: false };
}

const origin = (app: string) => `https://${app}.example.test`;
const CONFIG = {
  apiBaseUrl: origin("api"),
  baseUrl: origin("ulak"),
  appUrls: {
    kazan: origin("kazan"),
    skills: origin("skills"),
    kalkan: origin("kalkan"),
    otak: origin("otak"),
    drive: origin("drive"),
    chat: origin("chat"),
    mail: origin("mail"),
    ulak: origin("ulak"),
    account: origin("account"),
  },
  vaultUrl: origin("vault"),
  mailEnabled: true,
};

function show(config: typeof CONFIG = CONFIG): Promise<Screen> {
  return renderLive(
    <RuntimeConfigProvider config={config}>
      <NextIntlClientProvider locale="en" messages={messages} timeZone="UTC">
        <AppSettingsOverview organizationId="org-1" />
      </NextIntlClientProvider>
    </RuntimeConfigProvider>
  );
}

beforeEach(() => {
  grants = loadedGrants([]);
  canOpenKazan = true;
  prefixes = {
    data: {
      data: [
        { kind: "CONTROL", prefix: "CTL" },
        { kind: "ASSET", prefix: "AST" },
        { kind: "RISK", prefix: "RSK" },
        { kind: "EVIDENCE", prefix: "EVD" },
        { kind: "POLICY", prefix: "POL" },
        { kind: "VULNERABILITY", prefix: "KSE" },
        { kind: "RUNBOOK", prefix: "RBK" },
      ],
    },
    isError: false,
  };
  prefixesRequested = [];
  grantsRefetches = 0;
  prefixesRefetches = 0;
});

afterEach(cleanup);

describe("AppSettingsOverview", () => {
  test("lists the seven grantable apps in catalogue order", async () => {
    const screen = await show();
    const text = screen.text();
    const positions = (["kazan", "skills", "kalkan", "otak", "drive", "chat", "mail"] as const).map((app) =>
      text.indexOf(sharedEn.apps[app].name)
    );
    expect(positions.every((position) => position > -1)).toBe(true);
    expect([...positions].sort((a, b) => a - b)).toEqual(positions);
    expect(screen.byTag("h2")).toHaveLength(7);
  });

  test("leaves out Mail where the deployment does not serve it", async () => {
    const screen = await show({ ...CONFIG, mailEnabled: false });
    expect(screen.text()).not.toContain(sharedEn.apps.mail.name);
    expect(screen.byTag("h2")).toHaveLength(6);
  });

  test("marks an app Granted with its grant count, and one without grants Not granted", async () => {
    grants = loadedGrants([
      { id: "g1", app: "KAZAN" },
      { id: "g2", app: "KAZAN" },
      { id: "g3", app: "SKILLS" },
    ]);
    const screen = await show();
    const text = screen.text();
    expect(text.match(/Granted(?! through)/g)).toHaveLength(2);
    expect(text).toContain("Granted through 2 grants.");
    expect(text).toContain("Granted through 1 grant.");
    expect(text.match(/Not granted(?! to)/g)).toHaveLength(5);
  });

  test("a Not granted card says only owners can open it and links to /access", async () => {
    grants = loadedGrants([{ id: "g1", app: "KAZAN" }]);
    const screen = await show();
    expect(screen.text()).toContain(overview.ownersOnly);
    const links = screen.byAttribute("href", "/access");
    expect(links.map((link) => link.text)).toContain(overview.grantAccess);
    // Skills, Kalkan, Otak, Drive, Chat and Mail are not granted: one link each.
    expect(links.filter((link) => link.text === overview.grantAccess)).toHaveLength(6);
  });

  test("the Kazan summary shows the seven prefixes in card order and a link to its settings", async () => {
    const screen = await show();
    const text = screen.text();
    const lines = [
      `${texts.kazan.controlKeyPrefix}: CTL`,
      `${texts.kazan.assetKeyPrefix}: AST`,
      `${texts.kazan.riskKeyPrefix}: RSK`,
      `${texts.kazan.evidenceKeyPrefix}: EVD`,
      `${texts.kazan.policyKeyPrefix}: POL`,
      `${texts.kazan.vulnerabilityKeyPrefix}: KSE`,
      `${texts.kazan.runbookKeyPrefix}: RBK`,
    ];
    const positions = lines.map((line) => text.indexOf(line));
    expect(positions.every((position) => position > -1)).toBe(true);
    expect([...positions].sort((a, b) => a - b)).toEqual(positions);
    const link = screen.byAttribute("href", "/settings/apps/kazan")[0];
    expect(link?.text).toBe(overview.openSettings);
  });

  test("Skills, Kalkan, Otak, Drive, Chat and Mail show No settings yet.", async () => {
    const screen = await show();
    expect(screen.text().match(/No settings yet\./g)).toHaveLength(6);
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
    prefixes = { data: undefined, isError: true, error: new ApiError("down", { status: 500 }) };
    const screen = await show();
    expect(screen.byTag("h2")).toHaveLength(7);
    expect(screen.text()).toContain(texts.loadError);
    expect(screen.text().match(/No settings yet\./g)).toHaveLength(6);
    await screen.byText(texts.retry)?.click();
    expect(prefixesRefetches).toBe(1);
  });

  test("shows the loading line in the Kazan card while the prefixes load", async () => {
    prefixes = { isPending: true };
    const screen = await show();
    expect(screen.text()).toContain(texts.loadingSettings);
    expect(screen.text()).not.toContain(`${texts.kazan.vulnerabilityKeyPrefix}: KSE`);
    expect(screen.byTag("h2")).toHaveLength(7);
  });

  test("a viewer without the Kazan app sees the no-access line and no settings request", async () => {
    canOpenKazan = false;
    const screen = await show();
    expect(screen.text()).toContain(texts.noAccess.description);
    expect(screen.byAttribute("href", "/settings/apps/kazan")).toHaveLength(0);
    expect(prefixesRequested.every((enabled) => enabled === false)).toBe(true);
  });

  test("the no-access line has no second Grant access link on a Not granted Kazan card", async () => {
    canOpenKazan = false;
    grants = loadedGrants([]);
    const screen = await show();
    // One link on each of the seven cards' own access lines, none from the summary.
    expect(screen.byAttribute("href", "/access")).toHaveLength(7);
  });

  test("the no-access line leads to Access on a granted Kazan card", async () => {
    canOpenKazan = false;
    grants = loadedGrants([{ id: "g1", app: "KAZAN" }]);
    const screen = await show();
    expect(screen.byAttribute("href", "/access")).toHaveLength(6 + 1);
  });
});
