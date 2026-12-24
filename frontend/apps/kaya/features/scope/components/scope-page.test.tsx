import { afterAll, describe, expect, mock, test } from "bun:test";
import { NextIntlClientProvider } from "next-intl";
import type { ReactElement, ReactNode } from "react";
import { renderToStaticMarkup } from "react-dom/server";

import sharedMessages from "@oba/shared/locales/en";
import appMessages from "@/locales/en.json";
import type { DraftSession } from "@/features/versions/hooks/use-draft-session";

// The frame's reads are replaced; what stays above the page body is real.
let editing = false;

const SESSION: DraftSession = {
  scope: { kind: "PACK", packId: "k-1" },
  draftId: null,
  target: null,
  draft: null,
  draftLoading: false,
  stale: false,
  setDraftId: () => undefined,
};

// Copies, not the namespaces: mock.module rewrites a loaded module in place, so the
// afterAll restore would otherwise put the mocks back for the files that run later.
const actualNavigation = { ...(await import("next/navigation")) };
const actualScope = { ...(await import("../hooks/use-scope")) };
const actualContent = { ...(await import("../hooks/use-scope-content")) };
const actualEffective = { ...(await import("../hooks/use-effective")) };
const actualVersions = { ...(await import("@/features/versions/hooks/use-versions")) };
const actualSession = { ...(await import("@/features/versions/hooks/use-draft-session")) };
const actualTree = { ...(await import("./pack-tree")) };
const actualMembers = { ...(await import("@/features/members/hooks/use-members")) };

mock.module("next/navigation", () => ({
  ...actualNavigation,
  usePathname: () => "/rules",
  useSearchParams: () => new URLSearchParams(""),
}));
mock.module("../hooks/use-scope", () => ({
  ...actualScope,
  useScope: () => ({
    scope: { kind: "PACK", packId: "k-1" },
    options: { repositories: [], packs: [{ value: "pack:k-1", label: "village" }] },
    owners: [],
    release: null,
    setScope: () => undefined,
    loading: false,
    error: null,
    retry: () => undefined,
  }),
}));
const READY = {
  status: "ready",
  files: [],
  owners: [],
  release: null,
  newestReleaseNumber: null,
  version: {
    id: "v-1",
    number: 1,
    status: "APPROVED",
    files: [],
    proposedBy: "u-1",
    decidedAt: "2026-12-18T10:00:00Z",
  },
};
let content: object = READY;
mock.module("../hooks/use-scope-content", () => ({
  ...actualContent,
  useScopeContent: () => content,
}));
mock.module("../hooks/use-effective", () => ({
  ...actualEffective,
  useShowInherited: () => [false, () => undefined],
  usePackEffective: () => ({ data: { success: true, data: [] }, error: null }),
}));
mock.module("@/features/versions/hooks/use-versions", () => ({
  ...actualVersions,
  useVersionDetails: () => [],
}));
mock.module("@/features/versions/hooks/use-draft-session", () => ({
  ...actualSession,
  useDraftSession: () =>
    editing
      ? {
          ...SESSION,
          draftId: "d-2",
          target: { id: "k-1", name: "village" },
          draft: { id: "d-2", number: 2, files: [] },
        }
      : SESSION,
}));
mock.module("./pack-tree", () => ({ ...actualTree, PackTree: () => null }));
mock.module("@/features/members/hooks/use-members", () => ({
  ...actualMembers,
  useMembers: () => ({ data: { data: [{ userId: "u-1", displayName: "Mert" }] } }),
}));
afterAll(() => {
  mock.module("next/navigation", () => actualNavigation);
  mock.module("../hooks/use-scope", () => actualScope);
  mock.module("../hooks/use-scope-content", () => actualContent);
  mock.module("../hooks/use-effective", () => actualEffective);
  mock.module("@/features/versions/hooks/use-versions", () => actualVersions);
  mock.module("@/features/versions/hooks/use-draft-session", () => actualSession);
  mock.module("./pack-tree", () => actualTree);
  mock.module("@/features/members/hooks/use-members", () => actualMembers);
});

const { ScopePage } = await import("./scope-page");

const messages = { ...sharedMessages, ...appMessages };

/** A static render inside the app's real English messages, as its provider gives them. */
function markup(node: ReactElement): string {
  return renderToStaticMarkup(
    <NextIntlClientProvider locale="en" messages={messages} timeZone="UTC">
      {node}
    </NextIntlClientProvider>
  );
}

function render(variant: "list" | "detail"): string {
  return markup(
    <ScopePage title="Rules" description="The rules." variant={variant}>
      {(): ReactNode => <article>document</article>}
    </ScopePage>
  );
}

const SOURCE_LINE = "Pack village: version 1 (approved), 0 files.";
const OLDER_RELEASE = "an older release";

describe("ScopePage frame", () => {
  test("a list shows its heading and its source line, with no Show inherited checkbox", () => {
    editing = false;
    const html = render("list");
    expect(html).toContain(SOURCE_LINE);
    expect(html).toContain("Proposed by ");
    expect(html).toContain('href="/?userId=u-1"');
    expect(html).toContain(">Mert</a>");
    expect(html).toContain(', approved <time dateTime="2026-12-18T10:00:00Z"');
    expect(html).toContain('href="/changes/v-1"');
    expect(html).toContain(">Open version 1</a>");
    expect(html).not.toContain(OLDER_RELEASE);
    expect(html).toContain(">Rules</h1>");
    expect(html).not.toContain("Show inherited");
  });

  test("a document gets the source behind its label, above the page body", () => {
    editing = false;
    const html = render("detail");
    expect(html).not.toContain(SOURCE_LINE);
    expect(html).toContain(">Pack village</button>");
    expect(html.indexOf(">Pack village</button>")).toBeLessThan(html.indexOf("document"));
  });

  test("no page offers to start a draft, with or without an open change", () => {
    for (const open of [false, true]) {
      editing = open;
      for (const variant of ["list", "detail"] as const) {
        const html = render(variant);
        expect(html).not.toContain("Start a draft");
        expect(html).not.toContain("Save to draft");
        expect(html).toContain("document");
      }
    }
    editing = false;
  });

  /** The empty state reads its title and description from the scope page messages. */
  test("a scope with nothing to show names why, for a repository and for a pack", () => {
    content = { status: "empty", reason: "no-release" };
    expect(render("list")).toContain("No release yet");
    content = { status: "empty", reason: "unknown-pack" };
    const html = render("list");
    expect(html).toContain("Pack not found");
    expect(html).toContain("This pack no longer exists in the organization. Choose another scope.");
    content = READY;
  });
});
