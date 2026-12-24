import { describe, expect, test } from "bun:test";
import { createTranslator, type Messages } from "next-intl";

import en from "@/locales/en.json";

import {
  isPersonalAccount,
  organizationPlanText,
  organizationText,
  unusedDays,
} from "./account-text";

// The real English messages, typed as the app's provider types them, so each
// text is checked as a reader sees it.
const messages: Messages = en;
const t = createTranslator({ locale: "en", messages, namespace: "accounts" });
const tPlan = createTranslator({ locale: "en", messages, namespace: "claudePlan" });

describe("isPersonalAccount", () => {
  /** A personal account is defined by having no organization, not by a missing name. */
  test("is personal only without an organization id and name", () => {
    expect(isPersonalAccount({})).toBe(true);
    expect(isPersonalAccount({ accountOrganizationUuid: " ", accountOrganizationName: null })).toBe(
      true
    );
    expect(isPersonalAccount({ accountOrganizationUuid: "org-1" })).toBe(false);
    expect(isPersonalAccount({ accountOrganizationName: "Korur" })).toBe(false);
  });
});

describe("organizationText", () => {
  test("names the organization, else Personal, else Not reported for an unnamed organization", () => {
    expect(organizationText(t, { accountOrganizationName: "Korur" })).toBe("Korur");
    expect(organizationText(t, { accountOrganizationName: null })).toBe("Personal");
    expect(organizationText(t, {})).toBe("Personal");
    expect(organizationText(t, { accountOrganizationUuid: "org-1" })).toBe("Not reported");
  });
});

describe("organizationPlanText", () => {
  /** The plan reads as words, never as the raw values Claude Code reports. */
  test("puts the organization or Personal first, then the readable plan", () => {
    expect(
      organizationPlanText(t, tPlan, {
        accountOrganizationUuid: "org-1",
        accountOrganizationName: "Korur",
        billingType: "stripe_subscription",
        seatTier: "max_5x",
      })
    ).toBe("Korur · Subscription · Max 5x");
    expect(organizationPlanText(t, tPlan, { billingType: "stripe_subscription" })).toBe(
      "Personal · Subscription"
    );
    expect(organizationPlanText(t, tPlan, {})).toBe("Personal");
  });
});

describe("unusedDays", () => {
  const now = Date.parse("2026-12-20T12:00:00Z");
  test("gives the days from 30 days without use, else null", () => {
    expect(unusedDays("2026-11-10T12:00:00Z", now)).toBe(40);
    expect(unusedDays("2026-12-01T12:00:00Z", now)).toBeNull();
    expect(unusedDays(null, now)).toBeNull();
    expect(unusedDays("not a date", now)).toBeNull();
  });
});
