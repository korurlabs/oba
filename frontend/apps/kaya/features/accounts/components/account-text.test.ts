import { describe, expect, test } from "bun:test";
import { createTranslator, type Messages } from "next-intl";

import en from "@/locales/en.json";

import { organizationText, tierText } from "./account-text";

// The real English messages, typed as the app's provider types them, so each
// text is checked as a reader sees it.
const messages: Messages = en;
const t = createTranslator({ locale: "en", messages, namespace: "accounts" });

describe("tierText", () => {
  /** An account that reported neither says so instead of showing an empty cell. */
  test("prefers the seat tier, then the billing type", () => {
    expect(tierText(t, { seatTier: "max_20x", billingType: "stripe_subscription" })).toBe(
      "max_20x"
    );
    expect(tierText(t, { seatTier: null, billingType: "stripe_subscription" })).toBe(
      "stripe_subscription"
    );
    expect(tierText(t, { seatTier: "", billingType: undefined })).toBe("Not reported");
  });
});

describe("organizationText", () => {
  /** An account without an organization reads as Personal, never as an empty cell. */
  test("names the organization, else calls the account personal", () => {
    expect(organizationText(t, { accountOrganizationName: "Korur" })).toBe("Korur");
    expect(organizationText(t, { accountOrganizationName: null })).toBe("Personal");
    expect(organizationText(t, {})).toBe("Personal");
  });
});
