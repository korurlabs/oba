import { afterAll, afterEach, beforeEach, describe, expect, mock, test } from "bun:test";
import type { ReactNode } from "react";
import { NextIntlClientProvider } from "next-intl";
import sharedEn from "@oba/shared/locales/en.json";
import { ApiError } from "@oba/shared/api/axios";
import { cleanup, renderLive, type Screen } from "@oba/shared/testing/live-render";
import appEn from "@/locales/en.json";
import type { KeySequencePrefixesUpdateRequest } from "../schemas";

// The viewer's Kazan access, the prefixes query and the update mutation are
// stand-ins the test sets; the forms, their schemas, the fields and the
// messages are real. `saved` records each body the cards send.
interface Query {
  data?: unknown;
  isPending?: boolean;
  isError?: boolean;
  error?: unknown;
}

let canOpenKazan: boolean;
let prefixes: Query;
let requestedWith: boolean[];
let updatePending: boolean;
let saved: KeySequencePrefixesUpdateRequest[];
let refetches: number;

const actualCanOpen = { ...(await import("../hooks/use-can-open-app")) };
const actualPrefixes = { ...(await import("../hooks/use-key-prefixes")) };
const actualNavigation = { ...(await import("@oba/shared/libs/i18n/navigation")) };

mock.module("../hooks/use-can-open-app", () => ({
  ...actualCanOpen,
  useCanOpenApp: () => canOpenKazan,
}));
mock.module("../hooks/use-key-prefixes", () => ({
  ...actualPrefixes,
  useKeyPrefixes: (_organizationId: string, enabled: boolean) => {
    requestedWith.push(enabled);
    return {
      isPending: false,
      isError: false,
      ...prefixes,
      refetch: () => void (refetches += 1),
    };
  },
  useUpdateKeyPrefixes: () => ({
    isPending: updatePending,
    mutate: (body: KeySequencePrefixesUpdateRequest) => void saved.push(body),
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
  mock.module("../hooks/use-key-prefixes", () => actualPrefixes);
  mock.module("@oba/shared/libs/i18n/navigation", () => actualNavigation);
});

const { KazanSettingsSection } = await import("./kazan-settings-section");

const texts = appEn.appSettings;
const kazan = texts.kazan;
const organization = appEn.organization;

/** The cards in screen order, with the texts that name them. */
const CARDS = [
  {
    kind: "CONTROL",
    saved: "KCTL",
    title: kazan.controlKeysTitle,
    label: kazan.controlKeyPrefix,
    rule: kazan.controlKeyPrefixRule,
    invalid: kazan.controlKeyPrefixInvalid,
    existingKeys: kazan.controlExistingKeys,
  },
  {
    kind: "ASSET",
    saved: "KAST",
    title: kazan.assetKeysTitle,
    label: kazan.assetKeyPrefix,
    rule: kazan.assetKeyPrefixRule,
    invalid: kazan.assetKeyPrefixInvalid,
    existingKeys: kazan.assetExistingKeys,
  },
  {
    kind: "RISK",
    saved: "KRSK",
    title: kazan.riskKeysTitle,
    label: kazan.riskKeyPrefix,
    rule: kazan.riskKeyPrefixRule,
    invalid: kazan.riskKeyPrefixInvalid,
    existingKeys: kazan.riskExistingKeys,
  },
  {
    kind: "EVIDENCE",
    saved: "KEVD",
    title: kazan.evidenceKeysTitle,
    label: kazan.evidenceKeyPrefix,
    rule: kazan.evidenceKeyPrefixRule,
    invalid: kazan.evidenceKeyPrefixInvalid,
    existingKeys: kazan.evidenceExistingKeys,
  },
  {
    kind: "POLICY",
    saved: "KPOL",
    title: kazan.policyKeysTitle,
    label: kazan.policyKeyPrefix,
    rule: kazan.policyKeyPrefixRule,
    invalid: kazan.policyKeyPrefixInvalid,
    existingKeys: kazan.policyExistingKeys,
  },
  {
    kind: "VULNERABILITY",
    saved: "KVE",
    title: kazan.keysTitle,
    label: kazan.vulnerabilityKeyPrefix,
    rule: kazan.vulnerabilityKeyPrefixRule,
    invalid: kazan.vulnerabilityKeyPrefixInvalid,
    existingKeys: kazan.existingKeys,
  },
  {
    kind: "PLAYBOOK",
    saved: "KPBK",
    title: kazan.playbookKeysTitle,
    label: kazan.playbookKeyPrefix,
    rule: kazan.playbookKeyPrefixRule,
    invalid: kazan.playbookKeyPrefixInvalid,
    existingKeys: kazan.playbookExistingKeys,
  },
] as const;

function show(canEdit = true): Promise<Screen> {
  return renderLive(
    <NextIntlClientProvider locale="en" messages={{ ...sharedEn, ...appEn }} timeZone="UTC">
      <KazanSettingsSection organizationId="org-1" canEdit={canEdit} />
    </NextIntlClientProvider>
  );
}

function input(screen: Screen, index: number) {
  const field = screen.byTag("input")[index];
  if (!field) throw new Error(`no input ${index}`);
  return field;
}

function saveButton(screen: Screen, index: number) {
  return screen.byAttribute("type", "submit")[index] ?? null;
}

beforeEach(() => {
  canOpenKazan = true;
  prefixes = {
    data: {
      data: [
        { kind: "CONTROL", prefix: "KCTL" },
        { kind: "ASSET", prefix: "KAST" },
        { kind: "RISK", prefix: "KRSK" },
        { kind: "EVIDENCE", prefix: "KEVD" },
        { kind: "POLICY", prefix: "KPOL" },
        { kind: "VULNERABILITY", prefix: "KVE" },
        { kind: "PLAYBOOK", prefix: "KPBK" },
      ],
    },
  };
  requestedWith = [];
  updatePending = false;
  saved = [];
  refetches = 0;
});

afterEach(cleanup);

describe("KazanSettingsSection", () => {
  test("shows the control, asset, risk, evidence, policy, vulnerability and playbook cards in that order, one field each", async () => {
    const screen = await show();
    const text = screen.text();
    const positions = CARDS.map((card) => text.indexOf(card.title));
    expect(positions.every((position) => position > -1)).toBe(true);
    expect([...positions].sort((a, b) => a - b)).toEqual(positions);
    expect(screen.byTag("input")).toHaveLength(CARDS.length);
    expect(screen.byTag("form")).toHaveLength(CARDS.length);
  });

  CARDS.forEach((card, index) => {
    describe(`${card.kind} card`, () => {
      test("shows the label, the rule, the saved prefix, an example key and the hint", async () => {
        const screen = await show();
        const text = screen.text();
        expect(text).toContain(card.label);
        expect(text).toContain(card.rule);
        expect(input(screen, index).value).toBe(card.saved);
        expect(text).toContain(`${kazan.example}: ${card.saved}-01`);
        expect(text).toContain(card.existingKeys);
      });

      test("an invalid value shows its own inline error as typed and disables its Save", async () => {
        const screen = await show();
        expect(screen.text()).not.toContain(card.invalid);
        for (const bad of ["K", "1AB", "KVE-X", "ABCDEFGHIJK"]) {
          await input(screen, index).change(bad);
          expect(screen.text()).toContain(card.invalid);
          expect(saveButton(screen, index)?.disabled).toBe(true);
        }
      });

      test("the example key follows a valid typed value and keeps the saved one for an invalid value", async () => {
        const screen = await show();
        await input(screen, index).change("abc");
        expect(screen.text()).toContain(`${kazan.example}: ABC-01`);
        await input(screen, index).change("K");
        expect(screen.text()).toContain(`${kazan.example}: ${card.saved}-01`);
      });

      test("Save is disabled until the prefix changes, also for a lower-case copy of the saved one", async () => {
        const screen = await show();
        expect(saveButton(screen, index)?.disabled).toBe(true);
        await input(screen, index).change(card.saved.toLowerCase());
        expect(saveButton(screen, index)?.disabled).toBe(true);
        await input(screen, index).change("ABC");
        expect(saveButton(screen, index)?.disabled).toBe(false);
      });

      test("submitting sends only this kind's prefix, trimmed and upper-cased", async () => {
        const screen = await show();
        // A change typed in another card is not sent with this one.
        await input(screen, (index + 1) % CARDS.length).change("OTHER");
        await input(screen, index).change(" abc ");
        await screen.byTag("form")[index]?.submit();
        await screen.settle();
        expect(saved).toEqual([{ prefixes: [{ kind: card.kind, prefix: "ABC" }] }]);
      });

      test("submitting an invalid prefix sends nothing", async () => {
        const screen = await show();
        await input(screen, index).change("1AB");
        await screen.byTag("form")[index]?.submit();
        await screen.settle();
        expect(saved).toEqual([]);
      });
    });
  });

  test("reads Saving... and disables the fields while an update is pending", async () => {
    updatePending = true;
    const screen = await show();
    expect(saveButton(screen, 0)?.text).toBe(organization.saving);
    expect(saveButton(screen, 0)?.disabled).toBe(true);
    expect(input(screen, 0).disabled).toBe(true);
  });

  test("a viewer who cannot edit sees the read-only note on each card, disabled fields and no Save", async () => {
    const screen = await show(false);
    expect(screen.text().split(organization.readOnlyNote)).toHaveLength(CARDS.length + 1);
    for (const index of CARDS.keys()) expect(input(screen, index).disabled).toBe(true);
    expect(screen.byAttribute("type", "submit")).toHaveLength(0);
  });

  test("without the Kazan app shows the no-access state with the Access link, no form and no request", async () => {
    canOpenKazan = false;
    const screen = await show();
    expect(screen.text()).toContain(texts.noAccess.title);
    expect(screen.byAttribute("href", "/access")[0]?.text).toBe(texts.noAccess.action);
    expect(screen.byTag("input")).toHaveLength(0);
    expect(requestedWith.every((enabled) => enabled === false)).toBe(true);
  });

  test("shows the loading outline while the prefixes load", async () => {
    prefixes = { isPending: true };
    const screen = await show();
    expect(screen.byAttribute("aria-label", texts.loadingSettings)).toHaveLength(1);
    expect(screen.byTag("input")).toHaveLength(0);
  });

  test("a load failure shows the error with a retry that asks again", async () => {
    prefixes = { data: undefined, isError: true, error: new ApiError("down", { status: 500 }) };
    const screen = await show();
    expect(screen.text()).toContain(appEn.errors.somethingWentWrong);
    expect(screen.byTag("input")).toHaveLength(0);
    await screen.byText(appEn.errors.tryAgain)?.click();
    expect(refetches).toBe(1);
  });
});
