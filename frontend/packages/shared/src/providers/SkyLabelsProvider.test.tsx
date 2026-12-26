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
  return (
    <>
      {[
        labels.close,
        labels.toggleMenu,
        labels.menu,
        labels.menuDescription,
        labels.resizeMenu,
        labels.collapse,
        labels.collapseMenu,
        labels.expandMenu,
      ].join("|")}
    </>
  );
}

describe("SkyLabelsProvider", () => {
  const cases: [Locale, AbstractIntlMessages, string][] = [
    [
      Locale.EN,
      en,
      "Close|Show or hide the menu|Menu|The pages and sections of the app|Resize the menu|Collapse|Collapse menu|Expand menu",
    ],
    [
      Locale.NL,
      nl,
      "Sluiten|Menu tonen of verbergen|Menu|De pagina&#x27;s en onderdelen van de app|Zijbalk vergroten of verkleinen|Inklappen|Menu inklappen|Menu uitklappen",
    ],
    [
      Locale.TR,
      tr,
      "Kapat|Menüyü göster veya gizle|Menü|Uygulamanın sayfaları ve bölümleri|Kenar çubuğunu yeniden boyutlandır|Daralt|Menüyü daralt|Menüyü genişlet",
    ],
  ];

  test.each(cases)(
    "gives sky the %s close, menu and resize texts from the shared messages",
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
