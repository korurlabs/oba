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
  repositoryCount: 3,
};

const READY: PeopleLookup = {
  ready: true,
  failed: false,
  agentsKnown: true,
  members: new Map([["u-ada", "Ada"]]),
  agents: new Map(),
};

function render(
  people: PeopleLookup,
  owners = [{ id: "p-1", name: "village" }],
  change: ChangeResponse = SUPERSEDED
) {
  return renderToStaticMarkup(
    <NextIntlClientProvider locale="en" messages={messages} timeZone="UTC">
      <ChangeRows
        changes={[change]}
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

  /** The name the API sent shows without waiting for the member list, linked by the user id. */
  test("a proposer named by the API shows at once", () => {
    const html = render({ ...READY, ready: false }, undefined, {
      ...SUPERSEDED,
      version: { ...SUPERSEDED.version, proposedBy: "u-grace", proposedByName: "Grace Hopper" },
    });
    expect(html).toContain('href="/?userId=u-grace">Grace Hopper</a>');
    expect(html).not.toContain("Loading the name");
  });

  /** The row says how many repositories compose the change's pack today. */
  test("a change says how many repositories it affects", () => {
    expect(render(READY)).toContain("Affects 3 repositories");
    expect(render(READY, undefined, { ...SUPERSEDED, repositoryCount: 1 })).toContain(
      "Affects 1 repository"
    );
    expect(render(READY, undefined, { ...SUPERSEDED, repositoryCount: 0 })).toContain(
      "Affects no repository"
    );
  });

  /** A server that sends no count leaves the line out, never "Affects NaN repositories". */
  test("a change without a count shows no reach line", () => {
    const html = render(READY, undefined, { ...SUPERSEDED, repositoryCount: undefined });
    expect(html).not.toContain("Affects");
    expect(html).not.toContain("NaN");
  });

  /** An approver the version records shows by the name the API sent. */
  test("an approved change names the approver the version records", () => {
    const html = render(READY, undefined, {
      ...SUPERSEDED,
      version: {
        ...SUPERSEDED.version,
        source: "MANUAL",
        approvedBy: "u-bob",
        approvedByName: "Bob",
      },
    });
    expect(html).toContain('Approved by <a title="Sessions of Bob"');
    expect(html).toContain('href="/?userId=u-bob">Bob</a>');
  });

  /**
   * A superseded seed reads as imported without review, not as waiting for an
   * owner, and its time is the approval, not the update its successor caused.
   */
  test("a superseded seed reads as imported and shows its approval time", () => {
    const html = render(READY);
    expect(html).toContain(">Approved earlier</span>");
    expect(html).not.toContain("Superseded");
    expect(html).toContain("Imported, no review");
    expect(html).not.toContain("Needs an owner");
    expect(html).toContain("Initial import");
    expect(html).toContain("No reason yet");
    expect(html).toContain('dateTime="2026-10-01T09:00:00Z"');
    expect(html).not.toContain("just now");
  });
});
