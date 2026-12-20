import { describe, expect, test } from "bun:test";
import { NextIntlClientProvider } from "next-intl";
import type { ReactElement } from "react";
import { renderToStaticMarkup } from "react-dom/server";

import sharedMessages from "@oba/shared/locales/en";
import appMessages from "@/locales/en.json";

import { RelativeTime } from "./relative-time";

const messages = { ...sharedMessages, ...appMessages };
const NOW = Date.parse("2026-12-01T12:00:00Z");

function markup(node: ReactElement): string {
  return renderToStaticMarkup(
    <NextIntlClientProvider locale="en" messages={messages} timeZone="UTC">
      {node}
    </NextIntlClientProvider>
  );
}

describe("RelativeTime", () => {
  /**
   * The age is the text, the instant is the machine-readable value and the exact moment with
   * seconds is the hover title.
   */
  test("shows the age and keeps the exact moment on hover", () => {
    const html = markup(<RelativeTime value="2026-12-01T08:59:05Z" now={NOW} />);
    expect(html).toContain('dateTime="2026-12-01T08:59:05Z"');
    expect(html).toContain(">3 h ago</time>");
    expect(html).toMatch(/title="[^"]*2026[^"]*:59:05[^"]*"/);
  });

  /** Without a time the element shows its fallback, and nothing when none is given. */
  test("shows the fallback when there is no time", () => {
    expect(markup(<RelativeTime value={null} now={NOW} />)).toBe("");
    expect(markup(<RelativeTime value={undefined} now={NOW} fallback="Never" />)).toBe("Never");
    expect(markup(<RelativeTime value="" now={NOW} fallback="-" />)).toBe("-");
  });
});
