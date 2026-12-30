import { describe, expect, test } from "bun:test";
import { NextIntlClientProvider } from "next-intl";
import { renderToStaticMarkup } from "react-dom/server";
import type { ObaAppId } from "../../constants/apps";
import en from "../../locales/en.json";
import nl from "../../locales/nl.json";
import tr from "../../locales/tr.json";
import { AppLogo } from "./app-logo";

const NAMES: [ObaAppId, string][] = [
  ["ulak", "Admin"],
  ["kazan", "Operate"],
  ["skills", "Skills"],
  ["kalkan", "Pages"],
  ["otak", "Relations"],
  ["drive", "Drive"],
  ["mail", "Mail"],
  ["account", "Account"],
];

describe("AppLogo", () => {
  test.each(NAMES)("shows the mark of %s beside the name %s in every language", (appId, name) => {
    for (const [locale, messages] of Object.entries({ en, nl, tr })) {
      const html = renderToStaticMarkup(
        <NextIntlClientProvider locale={locale} messages={messages} timeZone="UTC">
          <AppLogo appId={appId} />
        </NextIntlClientProvider>
      );

      expect(html).toContain(`</svg>${name}</span>`);
    }
  });
});
