import { describe, expect, test } from "bun:test";
import { NextIntlClientProvider } from "next-intl";
import { renderToStaticMarkup } from "react-dom/server";

import appMessages from "@/locales/en.json";

import { SessionStateBadge } from "./session-state-badge";
import type { SessionState } from "./wall-data";

function render(state: SessionState, ownSession: boolean): string {
  return renderToStaticMarkup(
    <NextIntlClientProvider locale="en" messages={appMessages} timeZone="UTC">
      <SessionStateBadge state={state} ownSession={ownSession} />
    </NextIntlClientProvider>
  );
}

describe("SessionStateBadge", () => {
  test("tells only the session's own user that it waits for them", () => {
    expect(render("waiting", true)).toContain(">Waiting for you<");
    const other = render("waiting", false);
    expect(other).toContain(">Waiting for input<");
    expect(other).not.toContain("Waiting for you");
  });

  test("a silent session reads as idle and says why", () => {
    const html = render("idle", false);
    expect(html).toContain(">Idle<");
    expect(html).toContain("No activity for 30 minutes or more");
  });

  test("an ended session reads as ended, not as done", () => {
    expect(render("ended", true)).toContain(">Ended<");
  });
});
