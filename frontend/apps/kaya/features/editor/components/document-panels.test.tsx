import { afterAll, describe, expect, mock, test } from "bun:test";
import { NextIntlClientProvider } from "next-intl";
import type { ReactElement } from "react";
import { renderToStaticMarkup } from "react-dom/server";

import sharedMessages from "@oba/shared/locales/en";
import appMessages from "@/locales/en.json";

import type { ChangeDetailResponse, Violation } from "@/features/changes/schemas";
import type { DependencyResponse } from "@/features/links/schemas";
import type { ScopeFile } from "@/features/scope/components/scope-files";
import type { FileDiffResponse } from "@/features/versions/schemas";

// The panels read the draft's change, the file's dependencies and a path diff
// through the query cache; those reads are replaced, the panels' rendering is real.
let violations: readonly Violation[] | null | undefined;
let dependencies: DependencyResponse | undefined;
let diff: FileDiffResponse[] | undefined;
const diffCalls: Array<[string, string | undefined, string | undefined]> = [];

// Copies, not the namespaces: mock.module rewrites a loaded module in place, so the
// afterAll restore would otherwise put the mocks back for the files that run later.
const actualNavigation = { ...(await import("next/navigation")) };
const actualChanges = { ...(await import("@/features/changes/hooks/use-changes")) };
const actualDependencies = { ...(await import("@/features/links/hooks/use-dependencies")) };
const actualVersions = { ...(await import("@/features/versions/hooks/use-versions")) };

mock.module("next/navigation", () => ({
  ...actualNavigation,
  useSearchParams: () => new URLSearchParams("scope=pack"),
}));
mock.module("@/features/changes/hooks/use-changes", () => ({
  ...actualChanges,
  useChange: () => ({
    data: { success: true, data: { violations } as unknown as ChangeDetailResponse },
    error: null,
  }),
}));
mock.module("@/features/links/hooks/use-dependencies", () => ({
  ...actualDependencies,
  useDependencies: () => ({
    data: dependencies === undefined ? undefined : { success: true, data: dependencies },
    error: null,
  }),
}));
mock.module("@/features/versions/hooks/use-versions", () => ({
  ...actualVersions,
  useVersionDiff: (versionId: string, against?: string, path?: string) => {
    diffCalls.push([versionId, against, path]);
    return {
      data: diff === undefined ? undefined : { success: true, data: diff },
      error: null,
    };
  },
}));
afterAll(() => {
  mock.module("next/navigation", () => actualNavigation);
  mock.module("@/features/changes/hooks/use-changes", () => actualChanges);
  mock.module("@/features/links/hooks/use-dependencies", () => actualDependencies);
  mock.module("@/features/versions/hooks/use-versions", () => actualVersions);
});

const { ChecksPanel } = await import("./checks-panel");
const { DependencyPanel } = await import("./dependency-panel");
const { CompareView } = await import("./compare-view");

const messages = { ...sharedMessages, ...appMessages };

/** A static render inside the app's real English messages, as its provider gives them. */
function markup(node: ReactElement): string {
  return renderToStaticMarkup(
    <NextIntlClientProvider locale="en" messages={messages} timeZone="UTC">
      {node}
    </NextIntlClientProvider>
  );
}

function file(path: string): ScopeFile {
  return {
    path,
    mode: "FILE",
    sha256: null,
    size: null,
    target: null,
    alwaysOn: null,
    versionId: "v-1",
    ownerId: "k-1",
  };
}

describe("ChecksPanel", () => {
  /** ChecksPanel without a draft says that checks run on the viewer's own draft. */
  test("without a draft it says checks run on the viewer's own draft", () => {
    const html = markup(<ChecksPanel draftId={null} />);
    expect(html).toContain("Checks run on your own draft");
  });

  /** ChecksPanel says a draft without violations may be submitted and raises no alert. */
  test("a draft with no violations may be submitted", () => {
    violations = [];
    const html = markup(<ChecksPanel draftId="d-1" />);
    expect(html).toContain("may be submitted");
    expect(html).not.toContain('role="alert"');
  });

  /** ChecksPanel lists each violation as an alert with its path and message, as plain text. */
  test("violations are listed with their path and message", () => {
    violations = [
      { path: ".agents/rules/x.md", rule: "PATH", message: "Name the <path> clearly" },
      { rule: "NAME" },
    ];
    const html = markup(<ChecksPanel draftId="d-1" />);
    expect(html).toContain('role="alert"');
    expect(html).toContain(".agents/rules/x.md");
    expect(html).toContain("Name the &lt;path&gt; clearly");
    // A rule without a message reads as words, never as its code.
    expect(html).toContain(">Name</li>");
  });
});

describe("DependencyPanel", () => {
  const CONVENTION = "docs/private/conventions/general/a.md";
  const files = [file(CONVENTION), file("docs/b.md")];

  /** DependencyPanel says so when the file links to nothing and nothing uses it. */
  test("an empty answer says it links to nothing and nothing uses it", () => {
    dependencies = { path: "docs/a.md", kind: "CONVENTION", linksTo: [], usedBy: [] };
    const html = markup(<DependencyPanel file={files[0]!} files={files} />);
    expect(html).toContain("It links to nothing, and nothing uses it.");
  });

  /** DependencyPanel lists links both ways with relation and status; only a found file links. */
  test("lists what the file links to and what uses it, with the relation and the status", () => {
    dependencies = {
      path: ".agents/rules/r.md",
      kind: "RULE",
      linksTo: [
        {
          path: CONVENTION,
          kind: null,
          relation: "RULE_CONVENTION",
          status: "FOUND",
          versionId: "v-1",
        },
        {
          path: "docs/gone.md",
          kind: null,
          relation: "MARKDOWN_LINK",
          status: "BROKEN",
          versionId: null,
        },
      ],
      usedBy: [
        {
          path: ".agents/skills/kazan/SKILL.md",
          kind: "SKILL",
          relation: "SKILL_PART",
          status: "FOUND",
          versionId: "v-1",
        },
      ],
    };
    const html = markup(<DependencyPanel file={files[1]!} files={files} />);
    expect(html).toContain("Links to");
    expect(html).toContain("Used by");
    expect(html).toContain("Convention the rule cites");
    expect(html).toContain("Markdown link");
    expect(html).toContain("Skill made of this part");
    expect(html).toContain("Missing in this scope");
    // A found entry is a link that keeps the scope; a missing one is plain text.
    expect(html).toMatch(
      /<a [^>]*href="[^"]*scope=pack[^"]*"[^>]*><code[^>]*>docs\/private\/conventions\/general\/a\.md/
    );
    expect(html).not.toMatch(/<a [^>]*><code[^>]*>docs\/gone\.md/);
  });
});

describe("CompareView", () => {
  /** CompareView asks for the diff of its one path between the two versions. */
  test("reads the diff of one path between the two versions", () => {
    diffCalls.length = 0;
    diff = [];
    markup(<CompareView versionId="v-9" against="v-3" path="AGENTS.md" side="change" />);
    expect(diffCalls).toEqual([["v-9", "v-3", "AGENTS.md"]]);
  });

  /** CompareView says there is no difference and names the side it compares with. */
  test("an empty diff says there is no difference", () => {
    diff = [];
    const html = markup(
      <CompareView versionId="v-9" against="v-3" path="AGENTS.md" side="current" />
    );
    expect(html).toContain("No difference");
    expect(html).toContain("the current version");
  });

  /** CompareView shows the diff of its path and says which two versions it compares. */
  test("a diff is shown for its path", () => {
    diff = [
      {
        path: "AGENTS.md",
        change: "MODIFIED",
        binary: false,
        unifiedDiff: "--- a/AGENTS.md\n+++ b/AGENTS.md\n@@ -1 +1 @@\n-old\n+new\n",
      },
    ];
    const html = markup(
      <CompareView versionId="v-9" against="v-3" path="AGENTS.md" side="change" />
    );
    expect(html).toContain("From the version you opened to your change.");
    expect(html).toContain("AGENTS.md");
    expect(html).toContain("new");
  });
});
