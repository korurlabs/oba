import { describe, expect, test } from "bun:test";
import { NextIntlClientProvider } from "next-intl";
import { renderToStaticMarkup } from "react-dom/server";

import { LOCALE, messages } from "@/lib/i18n/messages";

import { RulesHelp } from "./rules-help";

describe("RulesHelp", () => {
  /** The help sets a rule beside a skill and a guardrail, each with an example. */
  test("sets a rule beside a skill and a guardrail, each with an example", () => {
    const html = renderToStaticMarkup(
      <NextIntlClientProvider locale={LOCALE} messages={messages} timeZone="UTC">
        <RulesHelp />
      </NextIntlClientProvider>
    );
    expect(html).toContain("short do&#x27;s and don&#x27;ts");
    for (const term of ["Rule", "Skill", "Guardrail"]) {
      expect(html).toContain(`>${term}</dt>`);
    }
    expect(html).toContain("Example: Never edit an existing Flyway migration.");
    expect(html).toContain("a guardrail cannot");
  });
});
