import { describe, expect, test } from "bun:test";
import type { ReactNode } from "react";
import { renderToStaticMarkup } from "react-dom/server";
import { NextIntlClientProvider } from "next-intl";
import en from "@/locales/en.json";
import { NO_VALUE } from "../lib/display";
import { CriticalityChip } from "./register-chips";

function markup(children: ReactNode): string {
  return renderToStaticMarkup(
    <NextIntlClientProvider locale="en" messages={en} timeZone="UTC">
      {children}
    </NextIntlClientProvider>
  );
}

describe("CriticalityChip", () => {
  test("names the criticality", () => {
    expect(markup(<CriticalityChip criticality="HIGH" />)).toContain(en.compliance.assets.cia.HIGH);
  });

  test("shows the dash while a level is unset", () => {
    const html = markup(<CriticalityChip criticality={null} />);
    expect(html).toContain(NO_VALUE);
    expect(html).not.toContain('data-slot="badge"');
    expect(markup(<CriticalityChip criticality={undefined} />)).toContain(NO_VALUE);
  });
});
