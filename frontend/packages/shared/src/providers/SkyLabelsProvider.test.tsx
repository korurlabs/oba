import { describe, expect, test } from "bun:test";
import { useSkyLabels } from "@oba/ui/sky/labels";
import { NextIntlClientProvider, type AbstractIntlMessages } from "next-intl";
import { renderToStaticMarkup } from "react-dom/server";

import en from "../locales/en.json";
import nl from "../locales/nl.json";
import tr from "../locales/tr.json";
import { Locale } from "../types";
import { SkyLabelsProvider } from "./SkyLabelsProvider";

function Labels() {
  const labels = useSkyLabels();
  return <>{[labels.close, labels.toggleMenu, labels.menu, labels.menuDescription].join("|")}</>;
}

describe("SkyLabelsProvider", () => {
  const cases: [Locale, AbstractIntlMessages, string][] = [
    [Locale.EN, en, "Close|Show or hide the menu|Menu|The pages and sections of the app"],
    [
      Locale.NL,
      nl,
      "Sluiten|Menu tonen of verbergen|Menu|De pagina&#x27;s en onderdelen van de app",
    ],
    [Locale.TR, tr, "Kapat|Menüyü göster veya gizle|Menü|Uygulamanın sayfaları ve bölümleri"],
  ];

  test.each(cases)(
    "gives sky the %s close and menu texts from the shared messages",
    (locale, messages, expected) => {
      const html = renderToStaticMarkup(
        <NextIntlClientProvider locale={locale} messages={messages}>
          <SkyLabelsProvider>
            <Labels />
          </SkyLabelsProvider>
        </NextIntlClientProvider>
      );
      expect(html).toBe(expected);
    }
  );
});
