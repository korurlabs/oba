import { afterAll, describe, expect, mock, test } from "bun:test";
import { NextIntlClientProvider } from "next-intl";
import type { ReactElement } from "react";
import { renderToStaticMarkup } from "react-dom/server";

import sharedMessages from "@oba/shared/locales/en";
import appMessages from "@/locales/en.json";
import type { VersionResponse } from "@/features/versions/schemas";

// The versions read is replaced; the table, its names and links are real.
const version = (overrides: Partial<VersionResponse>): VersionResponse => ({
  id: "v-1",
  packId: "p-1",
  number: 1,
  status: "DRAFT",
  proposedBy: "u-ada",
  source: "MANUAL",
  executableChange: false,
  createdAt: "2026-12-18T10:00:00Z",
  ...overrides,
});
let versions: VersionResponse[] = [];

// A copy, not the namespace: mock.module rewrites a loaded module in place, so the
// afterAll restore would otherwise put the mock back for the files that run later.
const actualPacks = { ...(await import("../hooks/use-packs")) };
mock.module("../hooks/use-packs", () => ({
  ...actualPacks,
  usePackVersions: () => ({
    data: { success: true, data: versions, pagination: null },
    error: null,
    refetch: () => undefined,
  }),
}));
afterAll(() => {
  mock.module("../hooks/use-packs", () => actualPacks);
});

const { PackVersions } = await import("./pack-versions");

const messages = { ...sharedMessages, ...appMessages };

/** A static render inside the app's real English messages, as its provider gives them. */
function markup(node: ReactElement): string {
  return renderToStaticMarkup(
    <NextIntlClientProvider locale="en" messages={messages} timeZone="UTC">
      {node}
    </NextIntlClientProvider>
  );
}

describe("PackVersions", () => {
  /** Each version names its proposer and approver as the API sent them, linked by their ids. */
  test("names who proposed and who approved each version", () => {
    versions = [
      version({
        id: "v-2",
        number: 2,
        status: "APPROVED",
        proposedBy: "u-bot",
        proposedByName: "build-agent",
        approvedBy: "u-bob",
        approvedByName: "Bob",
      }),
    ];
    const html = markup(<PackVersions packId="p-1" />);
    expect(html).toContain("Proposed by");
    expect(html).toContain("Approved by");
    expect(html).toContain('href="/?userId=u-bot">build-agent</a>');
    expect(html).toContain('href="/?userId=u-bob">Bob</a>');
  });

  /** A version nobody approved shows the empty marker in the approver column. */
  test("a version without an approver shows the empty marker", () => {
    versions = [version({ proposedByName: "Ada" })];
    const html = markup(<PackVersions packId="p-1" />);
    expect(html).toContain('href="/?userId=u-ada">Ada</a>');
    expect(html).toContain('<span class="text-muted-foreground">-</span>');
  });
});
