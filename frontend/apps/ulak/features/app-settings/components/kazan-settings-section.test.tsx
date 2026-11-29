import { afterAll, afterEach, beforeEach, describe, expect, mock, test } from "bun:test";
import type { ReactNode } from "react";
import { NextIntlClientProvider } from "next-intl";
import sharedEn from "@oba/shared/locales/en.json";
import { ApiError } from "@oba/shared/api/axios";
import { cleanup, renderLive, type Screen } from "@oba/shared/testing/live-render";
import appEn from "@/locales/en.json";

// The viewer's Kazan access, the settings query and the update mutation are
// stand-ins the test sets; the form, its schema, the field and the messages
// are real. `saved` records each prefix the form sends.
interface Query {
  data?: unknown;
  isPending?: boolean;
  isError?: boolean;
  error?: unknown;
}

let canOpenKazan: boolean;
let settings: Query;
let updatePending: boolean;
let saved: { vulnerabilityKeyPrefix: string }[];
let refetches: number;

const actualCanOpen = { ...(await import("../hooks/use-can-open-app")) };
const actualSettings = { ...(await import("../hooks/use-kazan-settings")) };
const actualNavigation = { ...(await import("@oba/shared/libs/i18n/navigation")) };

mock.module("../hooks/use-can-open-app", () => ({
  ...actualCanOpen,
  useCanOpenApp: () => canOpenKazan,
}));
mock.module("../hooks/use-kazan-settings", () => ({
  ...actualSettings,
  useKazanSettings: () => ({
    isPending: false,
    isError: false,
    ...settings,
    refetch: () => void (refetches += 1),
  }),
  useUpdateKazanSettings: () => ({
    isPending: updatePending,
    mutate: (body: { vulnerabilityKeyPrefix: string }) => void saved.push(body),
  }),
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
  mock.module("../hooks/use-can-open-app", () => actualCanOpen);
  mock.module("../hooks/use-kazan-settings", () => actualSettings);
  mock.module("@oba/shared/libs/i18n/navigation", () => actualNavigation);
});

const { KazanSettingsSection } = await import("./kazan-settings-section");

const texts = appEn.appSettings;
const kazan = texts.kazan;
const organization = appEn.organization;

function show(canEdit = true): Promise<Screen> {
  return renderLive(
    <NextIntlClientProvider locale="en" messages={{ ...sharedEn, ...appEn }} timeZone="UTC">
      <KazanSettingsSection organizationId="org-1" canEdit={canEdit} />
    </NextIntlClientProvider>
  );
}

function input(screen: Screen) {
  const field = screen.byTag("input")[0];
  if (!field) throw new Error("no input");
  return field;
}

function saveButton(screen: Screen) {
  return screen.byText(organization.saveChanges) ?? screen.byText(organization.saving);
}

beforeEach(() => {
  canOpenKazan = true;
  settings = { data: { data: { vulnerabilityKeyPrefix: "KVE" } } };
  updatePending = false;
  saved = [];
  refetches = 0;
});

afterEach(cleanup);

describe("KazanSettingsSection", () => {
  test("shows the rule before the input, the saved prefix and an example key", async () => {
    const screen = await show();
    const text = screen.text();
    expect(text.indexOf(kazan.vulnerabilityKeyPrefixRule)).toBeGreaterThan(-1);
    expect(input(screen).value).toBe("KVE");
    expect(text).toContain(`${kazan.example}: KVE-01`);
    expect(text).toContain(kazan.existingKeys);
  });

  test("an invalid value shows the inline error as typed and disables Save", async () => {
    const screen = await show();
    await input(screen).change("K");
    expect(screen.text()).toContain(kazan.vulnerabilityKeyPrefixInvalid);
    expect(saveButton(screen)?.disabled).toBe(true);
    for (const bad of ["1AB", "KVE-X", "ABCDEFGHIJK"]) {
      await input(screen).change(bad);
      expect(screen.text()).toContain(kazan.vulnerabilityKeyPrefixInvalid);
      expect(saveButton(screen)?.disabled).toBe(true);
    }
  });

  test("the example key follows a valid typed value and keeps the saved one for an invalid value", async () => {
    const screen = await show();
    await input(screen).change("kse");
    expect(screen.text()).toContain(`${kazan.example}: KSE-01`);
    await input(screen).change("K");
    expect(screen.text()).toContain(`${kazan.example}: KVE-01`);
  });

  test("Save is disabled until the prefix changes, also for a lower-case copy of the saved one", async () => {
    const screen = await show();
    expect(saveButton(screen)?.disabled).toBe(true);
    await input(screen).change("kve");
    expect(saveButton(screen)?.disabled).toBe(true);
    await input(screen).change("KSE");
    expect(saveButton(screen)?.disabled).toBe(false);
  });

  test("submitting a valid prefix sends it upper-cased", async () => {
    const screen = await show();
    await input(screen).change(" kse ");
    await screen.byTag("form")[0]?.submit();
    await screen.settle();
    expect(saved).toEqual([{ vulnerabilityKeyPrefix: "KSE" }]);
  });

  test("submitting an invalid prefix sends nothing", async () => {
    const screen = await show();
    await input(screen).change("1AB");
    await screen.byTag("form")[0]?.submit();
    await screen.settle();
    expect(saved).toEqual([]);
  });

  test("reads Saving... and disables the field while the update is pending", async () => {
    updatePending = true;
    const screen = await show();
    expect(screen.byText(organization.saving)?.disabled).toBe(true);
    expect(input(screen).disabled).toBe(true);
  });

  test("a viewer who cannot edit sees the read-only note, a disabled field and no Save", async () => {
    const screen = await show(false);
    expect(screen.text()).toContain(organization.readOnlyNote);
    expect(input(screen).disabled).toBe(true);
    expect(saveButton(screen)).toBeNull();
  });

  test("without the Kazan app shows the no-access state with the Access link and no form", async () => {
    canOpenKazan = false;
    const screen = await show();
    expect(screen.text()).toContain(texts.noAccess.title);
    expect(screen.byAttribute("href", "/access")[0]?.text).toBe(texts.noAccess.action);
    expect(screen.byTag("input")).toHaveLength(0);
  });

  test("a 403 APP_SEC_001 answer shows the no-access state", async () => {
    settings = {
      data: undefined,
      isError: true,
      error: new ApiError("denied", { status: 403, code: "APP_SEC_001" }),
    };
    const screen = await show();
    expect(screen.text()).toContain(texts.noAccess.title);
    expect(screen.byAttribute("href", "/access")).toHaveLength(1);
    expect(screen.byTag("input")).toHaveLength(0);
  });

  test("shows the loading outline while the settings load", async () => {
    settings = { isPending: true };
    const screen = await show();
    expect(screen.byAttribute("aria-label", texts.loadingSettings)).toHaveLength(1);
    expect(screen.byTag("input")).toHaveLength(0);
  });

  test("another load failure shows the error with a retry that asks again", async () => {
    settings = { data: undefined, isError: true, error: new ApiError("down", { status: 500 }) };
    const screen = await show();
    expect(screen.text()).toContain(appEn.errors.somethingWentWrong);
    expect(screen.byTag("input")).toHaveLength(0);
    await screen.byText(appEn.errors.tryAgain)?.click();
    expect(refetches).toBe(1);
  });
});
