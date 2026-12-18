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
    expect(html).toContain('<span class="text-muted-foreground">-</span>');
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
