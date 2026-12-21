import { afterAll, describe, expect, mock, test } from "bun:test";
import { NextIntlClientProvider } from "next-intl";
import { renderToStaticMarkup } from "react-dom/server";

import sharedMessages from "@oba/shared/locales/en";
import appMessages from "@/locales/en.json";

import type { MachineResponse } from "../schemas";

// The row menu reads the viewer and the machine mutations; it is replaced by an
// empty cell, the table itself is real.
const actualActions = { ...(await import("./machine-actions")) };
mock.module("./machine-actions", () => ({ ...actualActions, MachineActions: () => null }));
afterAll(() => {
  mock.module("./machine-actions", () => actualActions);
});

const { MachinesTable } = await import("./machines-table");

const MACHINE = {
  id: "m-1",
  machineName: "ada-mac",
  userId: "user-ada",
  userDisplayName: "Ada",
  claudeCodeVersion: null,
  account: null,
  usage: null,
  lastSeenAt: null,
  status: "ACTIVE",
  sessionCount: 3,
  memberStatus: "ACTIVE",
} as unknown as MachineResponse;

function render(machine: MachineResponse): string {
  return renderToStaticMarkup(
    <NextIntlClientProvider
      locale="en"
      messages={{ ...sharedMessages, ...appMessages }}
      timeZone="UTC"
    >
      <MachinesTable machines={[machine]} now={Date.parse("2026-12-01T00:00:00Z")} />
    </NextIntlClientProvider>
  );
}

describe("the machines table session count", () => {
  test("a null count shows a dash without a link to the wall", () => {
    const html = render({ ...MACHINE, sessionCount: null });
    expect(html).toContain(
      '<span class="text-muted-foreground" title="Only admins and the owner see this count.">-</span>'
    );
    expect(html).not.toContain("/?machineId=m-1");
  });

  test("a count links to the wall filtered by the machine", () => {
    const html = render(MACHINE);
    expect(html).toContain('href="/?machineId=m-1"');
    expect(html).toContain(">3</a>");
  });

  test("a zero count is a number, not a dash", () => {
    expect(render({ ...MACHINE, sessionCount: 0 })).toContain(">0</a>");
  });
});

describe("the machines table owner", () => {
  test("an active member shows no membership marker", () => {
    const html = render(MACHINE);
    expect(html).toContain('href="/?userId=user-ada"');
    expect(html).not.toContain(appMessages.machines.owner.disabled);
    expect(html).not.toContain(appMessages.machines.owner.formerMember);
  });

  test("a disabled member is marked disabled, with the reason on hover", () => {
    const html = render({ ...MACHINE, memberStatus: "DISABLED" });
    expect(html).toContain(`>${appMessages.machines.owner.disabled}<`);
    expect(html).toContain(
      `title="${appMessages.machines.owner.disabledHint.replaceAll("'", "&#x27;")}"`
    );
  });

  test("an owner without a membership is marked as no longer a member", () => {
    const html = render({ ...MACHINE, memberStatus: null });
    expect(html).toContain(`>${appMessages.machines.owner.formerMember}<`);
    expect(html).toContain('href="/?userId=user-ada"');
  });

  test("an answer without the membership status shows no marker", () => {
    const { memberStatus: _memberStatus, ...withoutStatus } = MACHINE;
    void _memberStatus;
    const html = render(withoutStatus as MachineResponse);
    expect(html).not.toContain(appMessages.machines.owner.disabled);
    expect(html).not.toContain(appMessages.machines.owner.formerMember);
  });

  test("an agent's key links its owner to the agent's runs", () => {
    const html = render({ ...MACHINE, userKind: "AGENT" });
    expect(html).toContain('href="/runs?agentUserId=user-ada"');
  });
});

describe("the machines table health", () => {
  const TOKEN = {
    id: "t-1",
    tokenPrefix: "kyt_abc",
    createdAt: "2026-01-01T00:00:00Z",
    expiresAt: "2027-06-01T00:00:00Z",
  };

  /** A revoked token leaves the machine without one: it records nothing, so it is never Active. */
  test("an active machine without a token says No token, not Active", () => {
    const html = render({ ...MACHINE, token: null, lastSeenAt: "2026-11-30T00:00:00Z" });
    expect(html).toContain("No token");
    expect(html).not.toContain(">Active<");
  });

  /** The API still returns an expired token, so the table checks the expiry itself. */
  test("an expired token says Token expired", () => {
    const html = render({
      ...MACHINE,
      token: { ...TOKEN, expiresAt: "2026-11-20T00:00:00Z" },
      lastSeenAt: "2026-11-19T00:00:00Z",
    });
    expect(html).toContain("Token expired");
  });

  test("a machine that never sent data waits for it and names no account yet", () => {
    const html = render({ ...MACHINE, token: TOKEN });
    expect(html).toContain("Waiting for first data");
    expect(html).toContain("No data yet");
  });

  /** Data that stopped weeks ago reads as stale, in the health and in the time. */
  test("a machine silent for weeks says so and marks its last data received", () => {
    const html = render({ ...MACHINE, token: TOKEN, lastSeenAt: "2026-11-01T00:00:00Z" });
    expect(html).toContain("No data for 30 days");
    expect(html).toContain("text-warning-text");
  });

  test("a machine with fresh data and a valid token is recording", () => {
    const html = render({ ...MACHINE, token: TOKEN, lastSeenAt: "2026-11-30T23:00:00Z" });
    expect(html).toContain("Recording");
  });
});
