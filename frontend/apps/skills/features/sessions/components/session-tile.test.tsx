import { afterAll, describe, expect, mock, test } from "bun:test";
import { NextIntlClientProvider } from "next-intl";
import { renderToStaticMarkup } from "react-dom/server";

import sharedMessages from "@oba/shared/locales/en";
import appMessages from "@/locales/en.json";

import type { SessionListResponse } from "../schemas";

// The tile reads the signed-in user to word a waiting session; that is
// replaced, the rendering is real.
const actualIdentity = { ...(await import("@/lib/identity/identity-context")) };
mock.module("@/lib/identity/identity-context", () => ({
  ...actualIdentity,
  useIdentity: () => ({
    me: { id: "user-ada" },
    organization: { organizationId: "org-1", name: "Acme", role: "MEMBER" },
    switchOrganization: () => undefined,
    can: () => false,
  }),
}));
afterAll(() => {
  mock.module("@/lib/identity/identity-context", () => actualIdentity);
});

const { SessionTile } = await import("./session-tile");

const NOW = Date.parse("2026-12-01T12:00:00Z");
const state = appMessages.sessions.state;

const SESSION: SessionListResponse = {
  id: "row-1",
  sessionId: "s-1",
  title: "Fix the tests",
  userId: "user-bob",
  userDisplayName: "Bob",
  machineId: "m-1",
  machineName: "bob-mac",
  ended: false,
  eventCount: 4,
  features: [],
  links: [],
  createdAt: "2026-12-01T11:58:00Z",
  lastEventAt: "2026-12-01T11:59:00Z",
};

function render(session: SessionListResponse): string {
  return renderToStaticMarkup(
    <NextIntlClientProvider
      locale="en"
      messages={{ ...sharedMessages, ...appMessages }}
      timeZone="UTC"
    >
      <SessionTile session={session} now={NOW} />
    </NextIntlClientProvider>
  );
}

describe("SessionTile", () => {
  /** The wall shows the waiting marker the session's own page shows, worded for its reader. */
  test("a waiting session shows the waiting marker", () => {
    expect(render({ ...SESSION, waiting: true })).toContain(`>${state.waiting}<`);
    expect(render({ ...SESSION, userId: "user-ada", waiting: true })).toContain(
      `>${state.waitingForYou}<`
    );
    const running = render(SESSION);
    expect(running).toContain(state.running);
    expect(running).not.toContain(state.waiting);
  });

  test("links an agent to its runs and a person to their sessions", () => {
    expect(render({ ...SESSION, userKind: "AGENT" })).toContain(
      'href="/runs?agentUserId=user-bob"'
    );
    expect(render({ ...SESSION, userKind: "HUMAN" })).toContain('href="/?userId=user-bob"');
  });

  /** The member the git email belongs to is a link, to their runs when an agent. */
  test("links the member the git email belongs to", () => {
    const html = render({
      ...SESSION,
      identityConflictUserId: "agent-1",
      identityConflictUserDisplayName: "Builder",
      identityConflictUserKind: "AGENT",
    });
    expect(html).toContain("Git email belongs to ");
    expect(html).toContain('href="/runs?agentUserId=agent-1"');
    expect(html).toContain(">Builder</a>");
  });

  test("the plan links to its Claude account, and stays text without one", () => {
    const linked = render({
      ...SESSION,
      accountId: "acc-1",
      accountEmail: "bob@korur.com",
      accountOrganizationName: "Korur",
    });
    expect(linked).toContain('href="/accounts/acc-1"');
    expect(linked).toContain('title="bob@korur.com · Korur"');
    expect(linked).toContain(">Korur</a>");
    const unlinked = render(SESSION);
    expect(unlinked).not.toContain("/accounts/");
    expect(unlinked).toContain(appMessages.sessions.tile.planUnknown);
  });
});
