import { afterAll, afterEach, beforeEach, describe, expect, mock, test } from "bun:test";
import type { ReactNode } from "react";
import { NextIntlClientProvider } from "next-intl";
import sharedEn from "@oba/shared/locales/en.json";
import { ApiError } from "@oba/shared/api/axios";
import { cleanup, renderLive, type Screen } from "@oba/shared/testing/live-render";
import appEn from "@/locales/en.json";

// The viewer's Kazan access, the settings queries and the update mutations are
// stand-ins the test sets; the forms, their schemas, the fields and the
// messages are real. `saved` and `controlSaved` record each body the forms
// send; the control and policy cards share the compliance update.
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
let compliance: Query;
let controlUpdatePending: boolean;
let controlSaved: { controlKeyPrefix: string; policyKeyPrefix?: string }[];
let complianceRefetches: number;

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
  useComplianceSettings: () => ({
    isPending: false,
    isError: false,
    ...compliance,
    refetch: () => void (complianceRefetches += 1),
  }),
  useUpdateComplianceSettings: () => ({
    isPending: controlUpdatePending,
    mutate: (body: { controlKeyPrefix: string; policyKeyPrefix?: string }) =>
      void controlSaved.push(body),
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

/** The vulnerability card's Save, the first submit button. */
function saveButton(screen: Screen) {
  return screen.byAttribute("type", "submit")[0] ?? null;
}

function controlInput(screen: Screen) {
  const field = screen.byAttribute("name", "controlKeyPrefix")[0];
  if (!field) throw new Error("no control key prefix input");
  return field;
}

/** The control card's Save, the second submit button after the vulnerability card's. */
function controlSaveButton(screen: Screen) {
  return screen.byAttribute("type", "submit")[1] ?? null;
}

function policyInput(screen: Screen) {
  const field = screen.byAttribute("name", "policyKeyPrefix")[0];
  if (!field) throw new Error("no policy key prefix input");
  return field;
}

/** The policy card's Save, the third submit button. */
function policySaveButton(screen: Screen) {
  return screen.byAttribute("type", "submit")[2] ?? null;
}

beforeEach(() => {
  canOpenKazan = true;
  settings = { data: { data: { vulnerabilityKeyPrefix: "KVE" } } };
  updatePending = false;
  saved = [];
  refetches = 0;
  compliance = { data: { data: { controlKeyPrefix: "KCTL", policyKeyPrefix: "KPOL" } } };
  controlUpdatePending = false;
  controlSaved = [];
  complianceRefetches = 0;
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

describe("KazanSettingsSection control key prefix", () => {
  test("shows its card after the vulnerability keys, with the rule, the saved prefix, an example and the hint", async () => {
    const screen = await show();
    const text = screen.text();
    expect(text.indexOf(kazan.controlKeysTitle)).toBeGreaterThan(text.indexOf(kazan.keysTitle));
    expect(text).toContain(kazan.controlKeyPrefix);
    expect(text).toContain(kazan.controlKeyPrefixRule);
    expect(controlInput(screen).value).toBe("KCTL");
    expect(text).toContain(`${kazan.example}: KCTL-01`);
    expect(text).toContain(kazan.controlExistingKeys);
  });

  test("an invalid value shows the inline error as typed and disables its Save", async () => {
    const screen = await show();
    expect(screen.text()).not.toContain(kazan.controlKeyPrefixInvalid);
    for (const bad of ["K", "1AB", "KCTL-X", "ABCDEFGHIJK"]) {
      await controlInput(screen).change(bad);
      expect(screen.text()).toContain(kazan.controlKeyPrefixInvalid);
      expect(controlSaveButton(screen)?.disabled).toBe(true);
    }
  });

  test("the example key follows a valid typed value and keeps the saved one for an invalid value", async () => {
    const screen = await show();
    await controlInput(screen).change("ctl");
    expect(screen.text()).toContain(`${kazan.example}: CTL-01`);
    await controlInput(screen).change("K");
    expect(screen.text()).toContain(`${kazan.example}: KCTL-01`);
  });

  test("Save is disabled until the prefix changes, also for a lower-case copy of the saved one", async () => {
    const screen = await show();
    expect(controlSaveButton(screen)?.disabled).toBe(true);
    await controlInput(screen).change("kctl");
    expect(controlSaveButton(screen)?.disabled).toBe(true);
    await controlInput(screen).change("CTL");
    expect(controlSaveButton(screen)?.disabled).toBe(false);
  });

  test("submitting a valid prefix sends it upper-cased through its own update only", async () => {
    const screen = await show();
    await controlInput(screen).change(" ctl ");
    await screen.byTag("form")[1]?.submit();
    await screen.settle();
    expect(controlSaved).toEqual([{ controlKeyPrefix: "CTL" }]);
    expect(saved).toEqual([]);
  });

  test("submitting an invalid prefix sends nothing", async () => {
    const screen = await show();
    await controlInput(screen).change("1AB");
    await screen.byTag("form")[1]?.submit();
    await screen.settle();
    expect(controlSaved).toEqual([]);
  });

  test("reads Saving... and disables the field while its update is pending", async () => {
    controlUpdatePending = true;
    const screen = await show();
    expect(controlSaveButton(screen)?.text).toBe(organization.saving);
    expect(controlSaveButton(screen)?.disabled).toBe(true);
    expect(controlInput(screen).disabled).toBe(true);
    expect(input(screen).disabled).toBe(false);
  });

  test("a viewer who cannot edit sees a disabled field and no Save", async () => {
    const screen = await show(false);
    expect(controlInput(screen).disabled).toBe(true);
    expect(screen.byAttribute("type", "submit")).toHaveLength(0);
    expect(screen.text().split(organization.readOnlyNote)).toHaveLength(4);
  });

  test("shows the loading outline in its card while the compliance settings load", async () => {
    compliance = { isPending: true };
    const screen = await show();
    // The control and the policy card each show their own outline.
    expect(screen.byAttribute("aria-label", texts.loadingSettings)).toHaveLength(2);
    expect(input(screen).value).toBe("KVE");
    expect(screen.byAttribute("name", "controlKeyPrefix")).toHaveLength(0);
  });

  test("a load failure stays in its card, with a retry that asks again", async () => {
    compliance = { data: undefined, isError: true, error: new ApiError("down", { status: 500 }) };
    const screen = await show();
    expect(screen.text()).toContain(appEn.errors.somethingWentWrong);
    expect(input(screen).value).toBe("KVE");
    expect(screen.byAttribute("name", "controlKeyPrefix")).toHaveLength(0);
    await screen.byText(appEn.errors.tryAgain)?.click();
    expect(complianceRefetches).toBe(1);
    expect(refetches).toBe(0);
  });
});

describe("KazanSettingsSection policy key prefix", () => {
  test("shows its card after the control keys, with the rule, the saved prefix, an example and the hint", async () => {
    const screen = await show();
    const text = screen.text();
    expect(text.indexOf(kazan.policyKeysTitle)).toBeGreaterThan(
      text.indexOf(kazan.controlKeysTitle)
    );
    expect(text).toContain(kazan.policyKeyPrefix);
    expect(text).toContain(kazan.policyKeyPrefixRule);
    expect(policyInput(screen).value).toBe("KPOL");
    expect(text).toContain(`${kazan.example}: KPOL-01`);
    expect(text).toContain(kazan.policyExistingKeys);
  });

  test("an invalid value shows the inline error as typed and disables its Save", async () => {
    const screen = await show();
    expect(screen.text()).not.toContain(kazan.policyKeyPrefixInvalid);
    for (const bad of ["K", "1AB", "KPOL-X", "ABCDEFGHIJK"]) {
      await policyInput(screen).change(bad);
      expect(screen.text()).toContain(kazan.policyKeyPrefixInvalid);
      expect(policySaveButton(screen)?.disabled).toBe(true);
    }
  });

  test("Save is disabled until the prefix changes, also for a lower-case copy of the saved one", async () => {
    const screen = await show();
    expect(policySaveButton(screen)?.disabled).toBe(true);
    await policyInput(screen).change("kpol");
    expect(policySaveButton(screen)?.disabled).toBe(true);
    await policyInput(screen).change("POL");
    expect(policySaveButton(screen)?.disabled).toBe(false);
  });

  test("submitting a valid prefix sends it upper-cased with the saved control key prefix", async () => {
    compliance = { data: { data: { controlKeyPrefix: "CTL", policyKeyPrefix: "KPOL" } } };
    const screen = await show();
    await controlInput(screen).change("ABC");
    await policyInput(screen).change(" pol ");
    await screen.byTag("form")[2]?.submit();
    await screen.settle();
    expect(controlSaved).toEqual([{ controlKeyPrefix: "CTL", policyKeyPrefix: "POL" }]);
    expect(saved).toEqual([]);
  });

  test("submitting an invalid prefix sends nothing", async () => {
    const screen = await show();
    await policyInput(screen).change("1AB");
    await screen.byTag("form")[2]?.submit();
    await screen.settle();
    expect(controlSaved).toEqual([]);
  });

  test("a viewer who cannot edit sees a disabled field", async () => {
    const screen = await show(false);
    expect(policyInput(screen).disabled).toBe(true);
  });

  test("a load failure stays in its card, with its own retry", async () => {
    compliance = { data: undefined, isError: true, error: new ApiError("down", { status: 500 }) };
    const screen = await show();
    expect(input(screen).value).toBe("KVE");
    expect(screen.byAttribute("name", "policyKeyPrefix")).toHaveLength(0);
    expect(screen.text().split(appEn.errors.somethingWentWrong)).toHaveLength(3);
  });
});
