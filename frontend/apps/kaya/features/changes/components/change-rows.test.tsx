import { describe, expect, test } from "bun:test";
import { NextIntlClientProvider, type Messages } from "next-intl";
import { renderToStaticMarkup } from "react-dom/server";

import en from "@/locales/en.json";

import type { ChangeResponse } from "../schemas";
import type { PeopleLookup } from "./change-data";
import { ChangeRows } from "./changes-page";

const messages: Messages = en;

const SUPERSEDED: ChangeResponse = {
  version: {
    id: "v-6",
    packId: "p-1",
    number: 6,
    status: "SUPERSEDED",
    baseVersionId: null,
    proposedBy: "u-ada",
    source: "SEED",
    reason: null,
    executableChange: true,
    manifestSha256: null,
    submittedAt: null,
    decidedAt: "2026-10-01T09:00:00Z",
    createdAt: "2026-10-01T09:00:00Z",
    updatedAt: "2026-12-20T09:00:00Z",
  },
  requiredRole: "OWNER",
  reviews: [],
};

const READY: PeopleLookup = {
  ready: true,
  failed: false,
  agentsKnown: true,
  members: new Map([["u-ada", "Ada"]]),
  agents: new Map(),
};

function render(people: PeopleLookup, owners = [{ id: "p-1", name: "village" }]) {
  return renderToStaticMarkup(
    <NextIntlClientProvider locale="en" messages={messages} timeZone="UTC">
      <ChangeRows
        changes={[SUPERSEDED]}
        owners={owners as never}
        ownersFailed={false}
        people={people}
        now={Date.parse("2026-12-20T09:00:00Z")}
      />
    </NextIntlClientProvider>
  );
}

describe("ChangeRows", () => {
  /** While the names load the proposer shows a placeholder, never "A former member". */
  test("a proposer shows a placeholder while the names load", () => {
    const html = render({ ...READY, ready: false });
    expect(html).toContain("Loading the name");
    expect(html).not.toContain("A former member");
  });

  /** The version links to its change, the pack and the proposer to their pages. */
  test("the version, pack and proposer are links", () => {
    const html = render(READY);
    expect(html).toContain('href="/changes/v-6">Version 6</a>');
    expect(html).toContain('href="/packs?pack=p-1">village</a>');
    expect(html).toContain('href="/?userId=u-ada">Ada</a>');
  });

  /**
   * A superseded seed reads as imported without review, not as waiting for an
   * owner, and its time is the approval, not the update its successor caused.
   */
  test("a superseded seed reads as imported and shows its approval time", () => {
    const html = render(READY);
    expect(html).toContain("Imported, no review");
    expect(html).not.toContain("Needs an owner");
    expect(html).toContain("Initial import");
    expect(html).toContain("No reason yet");
    expect(html).toContain('dateTime="2026-10-01T09:00:00Z"');
    expect(html).not.toContain("just now");
  });
});
