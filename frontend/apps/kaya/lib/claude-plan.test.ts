import { describe, expect, test } from "bun:test";
import { createTranslator, type Messages } from "next-intl";

import en from "@/locales/en.json";

import {
  accountPlanText,
  BILLING_TYPES,
  billingTypeLabel,
  humanize,
  planTierText,
  seatTierLabel,
  type ClaudePlanFields,
} from "./claude-plan";

// The real English messages, typed as the app's provider types them, so each
// label is checked as a reader sees it.
const messages: Messages = en;
const t = createTranslator({ locale: "en", messages, namespace: "claudePlan" });

function plan(overrides: Partial<ClaudePlanFields> = {}): ClaudePlanFields {
  return {
    accountOrganizationName: "Acme",
    billingType: "stripe_subscription",
    seatTier: null,
    ...overrides,
  };
}

describe("billingTypeLabel", () => {
  /** Each known billing type reads as its label from the locale file, never as the raw value. */
  test("names every billing type Claude Code reports", () => {
    expect(billingTypeLabel(t, "stripe_subscription")).toBe("Subscription");
    expect(billingTypeLabel(t, "stripe_subscription_contracted")).toBe("Contracted subscription");
    expect(billingTypeLabel(t, "stripe_subscription_enterprise_self_serve")).toBe(
      "Enterprise self-serve subscription"
    );
    expect(billingTypeLabel(t, "apple_subscription")).toBe("Apple subscription");
    expect(billingTypeLabel(t, "google_play_subscription")).toBe("Google Play subscription");
    expect(billingTypeLabel(t, "aws_marketplace")).toBe("AWS Marketplace");
    expect(billingTypeLabel(t, "c4e_consumption_trial")).toBe("Consumption trial");
    expect(billingTypeLabel(t, "usage_based")).toBe("Usage-based");
    for (const value of BILLING_TYPES) {
      const label = billingTypeLabel(t, value);
      expect(label).not.toContain("_");
      expect(label).not.toBe(value);
    }
  });

  /** An unknown billing type is humanized, also one named like an object property, never raw. */
  test("humanizes a billing type it does not know, and never shows it raw", () => {
    expect(billingTypeLabel(t, "prepaid_credits")).toBe("Prepaid credits");
    expect(billingTypeLabel(t, "toString")).toBe("ToString");
  });

  /** A missing or blank billing type gives no label, so the plan text leaves that part out. */
  test("is null when no billing type was reported", () => {
    expect(billingTypeLabel(t, null)).toBeNull();
    expect(billingTypeLabel(t, undefined)).toBeNull();
    expect(billingTypeLabel(t, "  ")).toBeNull();
  });
});

describe("humanize", () => {
  test("turns separators into spaces and capitalizes the first letter", () => {
    expect(humanize("max_5x")).toBe("Max 5x");
    expect(humanize("team_premium")).toBe("Team premium");
    expect(humanize("some--odd__value")).toBe("Some odd value");
  });
});

describe("seatTierLabel", () => {
  /** A seat tier reads humanized, and a missing or blank one gives no label. */
  test("humanizes the seat tier and is null when none was reported", () => {
    expect(seatTierLabel("max_20x")).toBe("Max 20x");
    expect(seatTierLabel("premium")).toBe("Premium");
    expect(seatTierLabel(null)).toBeNull();
    expect(seatTierLabel(undefined)).toBeNull();
    expect(seatTierLabel(" ")).toBeNull();
  });
});

describe("planTierText", () => {
  /** A narrow cell shows the seat tier when there is one, else the billing type, both readable. */
  test("prefers the seat tier and falls back to the billing type", () => {
    expect(planTierText(t, plan({ seatTier: "max_20x" }))).toBe("Max 20x");
    expect(planTierText(t, plan())).toBe("Subscription");
    expect(planTierText(t, plan({ seatTier: "", billingType: "usage_based" }))).toBe("Usage-based");
  });

  test("is null when neither was reported", () => {
    expect(planTierText(t, plan({ billingType: null }))).toBeNull();
    expect(planTierText(t, null)).toBeNull();
  });
});

describe("accountPlanText", () => {
  /** The plan text joins the organization, the billing label and the humanized seat tier. */
  test("joins the organization, the billing label and the seat tier", () => {
    expect(accountPlanText(t, plan())).toBe("Acme · Subscription");
    expect(accountPlanText(t, plan({ seatTier: "max_5x" }))).toBe("Acme · Subscription · Max 5x");
  });

  /** The plan text drops each part the account did not report, and is null when none is left. */
  test("leaves out the parts the account did not report", () => {
    expect(accountPlanText(t, plan({ accountOrganizationName: null }))).toBe("Subscription");
    expect(accountPlanText(t, plan({ billingType: "", seatTier: "premium" }))).toBe(
      "Acme · Premium"
    );
    expect(
      accountPlanText(t, plan({ accountOrganizationName: "", billingType: null, seatTier: null }))
    ).toBeNull();
    expect(accountPlanText(t, null)).toBeNull();
  });
});
