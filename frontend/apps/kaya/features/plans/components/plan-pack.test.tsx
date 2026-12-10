import { describe, expect, test } from "bun:test";
import { NextIntlClientProvider } from "next-intl";
import type { ReactElement } from "react";
import { renderToStaticMarkup } from "react-dom/server";

import appMessages from "@/locales/en.json";

import { PlanPack } from "./plan-pack";

/** A static render inside the app's real English messages, as its provider gives them. */
function markup(node: ReactElement): string {
  return renderToStaticMarkup(
    <NextIntlClientProvider locale="en" messages={appMessages} timeZone="UTC">
      {node}
    </NextIntlClientProvider>
  );
}

describe("PlanPack", () => {
  /** A plan's matched pack shows its name, linked to the pack's rules page. */
  test("a matched pack links to its page in the pack scope", () => {
    const html = markup(<PlanPack pack={{ id: "p-kagi", name: "kagi" }} spec />);
    expect(html).toContain('href="/rules?scope=pack%3Ap-kagi"');
    expect(html).toContain(">kagi</a>");
  });

  /** A spec without a pack reads None with the reason in its title; a session plan without one reads None and gives no reason. */
  test("a spec without a pack says why; a session plan just reads None", () => {
    expect(markup(<PlanPack pack={null} spec />)).toContain(
      `title="${appMessages.plans.pack.noPackTitle}"`
    );
    const session = markup(<PlanPack pack={null} spec={false} />);
    expect(session).toContain(">None</span>");
    expect(session).not.toContain("title=");
  });
});
