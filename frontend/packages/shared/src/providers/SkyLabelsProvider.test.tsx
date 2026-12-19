import { describe, expect, test } from "bun:test";
import { useSkyLabels } from "@oba/ui/sky/labels";
import { NextIntlClientProvider, type AbstractIntlMessages } from "next-intl";
import { renderToStaticMarkup } from "react-dom/server";

import en from "../locales/en.json";
import nl from "../locales/nl.json";
import tr from "../locales/tr.json";
import { Locale } from "../types";
import { SkyLabelsProvider } from "./SkyLabelsProvider";

function CloseLabel() {
  return <>{useSkyLabels().close}</>;
}

describe("SkyLabelsProvider", () => {
  const cases: [Locale, AbstractIntlMessages, string][] = [
    [Locale.EN, en, "Close"],
    [Locale.NL, nl, "Sluiten"],
    [Locale.TR, tr, "Kapat"],
  ];

  test.each(cases)(
    "gives sky the %s close text from the shared messages",
    (locale, messages, expected) => {
      const html = renderToStaticMarkup(
        <NextIntlClientProvider locale={locale} messages={messages}>
          <SkyLabelsProvider>
            <CloseLabel />
          </SkyLabelsProvider>
        </NextIntlClientProvider>
      );
      expect(html).toBe(expected);
    }
  );
});
