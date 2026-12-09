import { describe, expect, test } from "bun:test";
import { NextIntlClientProvider } from "next-intl";
import type { ReactElement } from "react";
import { renderToStaticMarkup } from "react-dom/server";

import sharedMessages from "@oba/shared/locales/en";
import appMessages from "@/locales/en.json";

import type { AccountListResponse } from "../schemas";
import { AccountProviderUsage, PROVIDER_USAGE_FIELDS } from "./account-provider-usage";
import { AccountUsage } from "./account-usage";

const messages = { ...sharedMessages, ...appMessages };

/** A static render inside the app's real English messages, as its provider gives them. */
function markup(node: ReactElement): string {
  return renderToStaticMarkup(
    <NextIntlClientProvider locale="en" messages={messages} timeZone="UTC">
      {node}
    </NextIntlClientProvider>
  );
}

const NOW = Date.parse("2026-10-23T12:25:00Z");
const PROVIDERS = ["CLAUDE", "CHATGPT", "GEMINI", "GROK", "DEEPSEEK"] as const;

function account(provider: AccountListResponse["provider"]): AccountListResponse {
  return {
    id: "a",
    provider,
    accountEmail: "ada@example.com",
    users: [],
    machines: 0,
    activeMachines: 0,
    usage: { state: "NO_SNAPSHOT", sharedWith: [] },
  };
}

describe("AccountUsage", () => {
  /** Only Claude reports usage, so every other provider's account says so instead of a blank. */
  test("says Not reported for this provider for every provider but Claude", () => {
    for (const provider of PROVIDERS.filter((p: string) => p !== "CLAUDE")) {
      const html = markup(<AccountUsage account={account(provider)} now={NOW} />);
      expect(html).toContain("Not reported for this provider");
    }
  });

  /** A Claude account never gets the other providers' not-reported text over its own usage. */
  test("a Claude account shows its own usage state, not that text", () => {
    const html = markup(<AccountUsage account={account("CLAUDE")} now={NOW} />);
    expect(html).not.toContain("Not reported for this provider");
  });
});

describe("AccountProviderUsage", () => {
  /** Provider usage is not connected yet, so no field may show a number that looks like usage. */
  test("shows every field as Not connected and no digit, for each provider", () => {
    const fieldCount = PROVIDER_USAGE_FIELDS.reduce(
      (sum: number, group: { fields: readonly string[] }) => sum + group.fields.length,
      0
    );
    for (const provider of PROVIDERS) {
      const html = markup(<AccountProviderUsage provider={provider} />);
      const values = html.match(/<dd[^>]*>([^<]*)<\/dd>/g) ?? [];
      expect(values).toHaveLength(fieldCount);
      for (const value of values) expect(value).toContain("Not connected");
      // Strip the markup first: class names and attributes may hold digits.
      const text = html.replace(/<[^>]*>/g, " ");
      expect(text).not.toMatch(/\d/);
      expect(text).toContain("Not connected");
    }
  });
});
