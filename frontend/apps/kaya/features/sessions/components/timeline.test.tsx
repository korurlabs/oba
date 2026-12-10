import { describe, expect, test } from "bun:test";
import { NextIntlClientProvider } from "next-intl";
import { renderToStaticMarkup } from "react-dom/server";

import appMessages from "@/locales/en.json";

import { Timeline } from "./timeline";

describe("Timeline", () => {
  /** A refused item renders the tool name, a refused badge and the reason. */
  test("a refused tool call reads as the tool, a refused badge and the reason", () => {
    const html = renderToStaticMarkup(
      <NextIntlClientProvider locale="en" messages={appMessages} timeZone="UTC">
        <Timeline
          items={[
            {
              kind: "refused",
              index: 0,
              at: "2026-10-20T09:00:00Z",
              call: {
                agentId: null,
                tool: "Bash",
                reason: "[Irreversible Local Destruction]",
                at: "2026-10-20T09:00:00Z",
                index: 0,
              },
            },
          ]}
        />
      </NextIntlClientProvider>
    );
    expect(html).toContain(">Bash<");
    expect(html).toContain(">refused<");
    expect(html).toContain("[Irreversible Local Destruction]");
  });
});
