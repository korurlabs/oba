import { afterAll, describe, expect, mock, test } from "bun:test";
import { NextIntlClientProvider } from "next-intl";
import type { ReactElement } from "react";
import { renderToStaticMarkup } from "react-dom/server";

import sharedMessages from "@oba/shared/locales/en";
import appMessages from "@/locales/en.json";
import type { Owner } from "@/features/scope/schemas";

// The version read and the member list are replaced; the line and its links are real.
const VERSION = {
  id: "v-7",
  packId: "p-1",
  number: 7,
  status: "APPROVED",
  proposedBy: "u-bot",
  source: "CLI",
  executableChange: false,
  decidedAt: "2026-12-18T14:02:00Z",
  createdAt: "2026-12-18T10:00:00Z",
  files: [],
};

// Copies, not the namespaces: mock.module rewrites a loaded module in place, so the
// afterAll restore would otherwise put the mocks back for the files that run later.
const actualVersions = { ...(await import("@/features/versions/hooks/use-versions")) };
const actualMembers = { ...(await import("@/features/members/hooks/use-members")) };
mock.module("@/features/versions/hooks/use-versions", () => ({
  ...actualVersions,
  useVersion: () => ({ data: { success: true, data: VERSION }, error: null }),
}));
// The member list leaves agents out, as the platform's does.
mock.module("@/features/members/hooks/use-members", () => ({
  ...actualMembers,
  useMembers: () => ({ data: { data: [] }, error: null }),
}));
afterAll(() => {
  mock.module("@/features/versions/hooks/use-versions", () => actualVersions);
  mock.module("@/features/members/hooks/use-members", () => actualMembers);
});

const { PackInForce } = await import("./pack-in-force");

const messages = { ...sharedMessages, ...appMessages };

/** A static render inside the app's real English messages, as its provider gives them. */
function markup(node: ReactElement): string {
  return renderToStaticMarkup(
    <NextIntlClientProvider locale="en" messages={messages} timeZone="UTC">
      {node}
    </NextIntlClientProvider>
  );
}

const LISTED: Owner = {
  id: "p-1",
  name: "backend",
  parentPackId: null,
  currentVersionId: "v-7",
  required: false,
  mountPaths: [],
  repositoryIds: [],
  lastChangedAt: "2026-12-18T14:02:00Z",
  lastChangedBy: "u-bot",
  lastChangedByName: "build-agent",
};

describe("PackInForce", () => {
  /** The pack list names the last change's proposer, an agent included, linked by the user id. */
  test("names the proposer of the last change from the pack list", () => {
    const html = markup(<PackInForce currentVersionId="v-7" listed={LISTED} />);
    expect(html).toContain('href="/changes/v-7">version 7</a>');
    expect(html).toContain('href="/?userId=u-bot">build-agent</a>');
    expect(html).toContain('dateTime="2026-12-18T14:02:00Z"');
    expect(html).not.toContain("A former member");
  });

  /** A list entry for another version is out of date, so the member list names the proposer. */
  test("ignores a list entry of another version", () => {
    const html = markup(
      <PackInForce currentVersionId="v-7" listed={{ ...LISTED, currentVersionId: "v-6" }} />
    );
    expect(html).not.toContain("build-agent");
    expect(html).toContain('href="/?userId=u-bot">A former member</a>');
  });
});
