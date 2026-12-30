import { describe, expect, test } from "bun:test";
import { NextIntlClientProvider } from "next-intl";
import { renderToStaticMarkup } from "react-dom/server";

import { LOCALE, messages } from "@/lib/i18n/messages";
import type { ReadyScope } from "@/features/scope/components";
import type { ScopeFile } from "@/features/scope/components/scope-files";

import { GuardrailDeliveredTo } from "./guardrail-delivered-to";

// A member's open change of pack p-1 adds a guardrail its current version
// does not hold yet.
const ADDED: ScopeFile = {
  path: ".agents/rules/guardrails/no-force.md",
  mode: "FILE",
  sha256: null,
  size: null,
  target: null,
  alwaysOn: null,
  versionId: "draft-1",
  ownerId: "p-1",
};
const READY = {
  files: [ADDED],
  edit: { target: { id: "p-1" } },
  owners: [],
  release: null,
  version: { packId: "p-1", files: [] },
} as unknown as ReadyScope;

describe("GuardrailDeliveredTo", () => {
  test("a guardrail only an open change holds lists no repositories", () => {
    const html = renderToStaticMarkup(
      <NextIntlClientProvider locale={LOCALE} messages={messages} timeZone="UTC">
        <GuardrailDeliveredTo file={ADDED} ready={READY} />
      </NextIntlClientProvider>
    );
    expect(html).toContain("Delivered to");
    expect(html).toContain("Not delivered until the change is approved.");
    expect(html).not.toContain("Every active repository");
  });
});
