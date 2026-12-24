import { describe, expect, test } from "bun:test";
import { NextIntlClientProvider, type Messages } from "next-intl";
import { renderToStaticMarkup } from "react-dom/server";

import en from "@/locales/en.json";

import type { ReleaseResponse } from "../schemas";
import { ReleaseRows } from "./repository-releases";

const messages: Messages = en;

const RELEASE: ReleaseResponse = {
  id: "rel-3",
  repositoryId: "r-1",
  number: 3,
  causeVersionId: "v-7",
  manifestSha256: "b".repeat(64),
  keyId: "key-1",
  fileCount: 40,
  createdAt: "2026-12-19T09:00:00Z",
  causePackId: "p-1",
  causePackName: "backend",
  causeVersionNumber: 7,
  causeVersionProposedBy: "u-ada",
  causeVersionProposedByName: "Ada Lovelace",
};

function render(release: ReleaseResponse) {
  return renderToStaticMarkup(
    <NextIntlClientProvider locale="en" messages={messages} timeZone="UTC">
      <ReleaseRows repositoryId="r-1" releases={[release]} />
    </NextIntlClientProvider>
  );
}

describe("ReleaseRows", () => {
  /** The cause reads as pack, version and proposer, each linked to its page. */
  test("a release names the pack, version and proposer behind it", () => {
    const html = render(RELEASE);
    expect(html).toContain('href="/packs?pack=p-1">backend</a>');
    expect(html).toContain('href="/changes/v-7">version 7</a>');
    expect(html).toContain(", proposed by ");
    expect(html).toContain('href="/?userId=u-ada">Ada Lovelace</a>');
    expect(html).not.toContain("View change");
  });

  /** A proposer who no longer exists reads as an unknown user, never as an id. */
  test("a proposer without a name reads as an unknown user", () => {
    const html = render({ ...RELEASE, causeVersionProposedByName: null });
    expect(html).toContain('href="/?userId=u-ada">Unknown user</a>');
    expect(html).not.toContain(">u-ada<");
  });

  /** A release that came without its cause's details still links the change. */
  test("a release without its cause's details links the change", () => {
    const html = render({
      ...RELEASE,
      causePackId: null,
      causePackName: null,
      causeVersionNumber: null,
      causeVersionProposedBy: null,
      causeVersionProposedByName: null,
    });
    expect(html).toContain('href="/changes/v-7">View change</a>');
    expect(html).not.toContain("proposed by");
  });
});
