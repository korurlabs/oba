import { afterAll, describe, expect, mock, test } from "bun:test";
import { NextIntlClientProvider } from "next-intl";
import type { ReactElement, ReactNode } from "react";
import { NuqsTestingAdapter } from "nuqs/adapters/testing";
import { renderToStaticMarkup } from "react-dom/server";

import sharedMessages from "@oba/shared/locales/en";
import appMessages from "@/locales/en.json";
import type { ReadyScope } from "@/features/scope/components";
import type { ScopeFile } from "@/features/scope/components/scope-files";
import type { EditSource } from "@/features/versions/hooks/use-change-write";

// The page frame, the convention list and the edit source read through the
// query cache; the frame hands over a loaded scope, and the table is real.
function doc(path: string, ownerId = "p-1"): ScopeFile {
  return {
    path,
    mode: "FILE",
    sha256: null,
    size: null,
    target: null,
    alwaysOn: null,
    versionId: ownerId === "p-1" ? "v-1" : "v-org",
    ownerId,
  };
}
// Two skills' references, one nested and inherited, beside the old location's docs.
const FLYWAY = doc(
  ".agents/skills/backend-persistence/references/62-flyway-migration-convention.md"
);
const TABLE = doc(".agents/skills/frontend-ui/references/10-table-convention.md");
const SHADCN = doc(".agents/skills/frontend-ui/references/08-shadcn/cli.md", "p-org");
const SKILL = doc(".agents/skills/frontend-ui/SKILL.md");
const INDEX = doc("docs/private/conventions/_index.md");
const CQRS = doc("docs/private/conventions/backend/03-service-cqrs-convention.md");
const SECURITY = doc("docs/private/conventions/security/01-secrets.md", "p-org");
const RULE = doc(".agents/rules/a.md");
const OLD_LABEL = "Other location";
const FLYWAY_KEY = ".agents/skills/backend-persistence/references";
const UI_KEY = ".agents/skills/frontend-ui/references";
const ALL_OPEN = [
  FLYWAY_KEY,
  UI_KEY,
  `${UI_KEY}/08-shadcn`,
  "docs/private/conventions",
  "docs/private/conventions/backend",
  "docs/private/conventions/security",
].join(",");
const owner = (id: string, name: string) => ({
  id,
  name,
  parentPackId: null,
  currentVersionId: null,
  required: false,
  mountPaths: [],
  repositoryIds: [],
});
const PACK = {
  files: [SECURITY, SHADCN, RULE, CQRS, TABLE, SKILL, INDEX, FLYWAY],
  edit: null,
  origins: new Map(),
  effective: new Map(),
  inherited: true,
  inheritedFilter: { shown: true, onChange: () => undefined },
  owners: [owner("p-1", "village"), owner("p-org", "org")],
  release: null,
  scope: { kind: "PACK", packId: "p-1" },
} as unknown as ReadyScope;
const REPOSITORY = {
  ...PACK,
  inherited: false,
  inheritedFilter: null,
  scope: { kind: "REPOSITORY", repositoryId: "r-1" },
} as unknown as ReadyScope;

/** A pack scope delivering only these files. */
const packWith = (files: ScopeFile[]) => ({ ...PACK, files }) as unknown as ReadyScope;

let ready: ReadyScope = PACK;
let description: string | null = null;
let askedVersions: readonly string[] | null = null;
let source: EditSource | null = { kind: "single", packId: "p-1", current: null };
const url = "scope=pack%3Ap-1&inherited=true&panel=links";

// Copies, not the namespaces: mock.module rewrites a loaded module in place, so the
// afterAll restore would otherwise put the mocks back for the files that run later.
const actualScope = { ...(await import("@/features/scope/components")) };
const actualNavigation = { ...(await import("next/navigation")) };
const actualSession = { ...(await import("@/features/versions/hooks/use-draft-session")) };
const actualWrite = { ...(await import("@/features/versions/hooks/use-change-write")) };
const actualConventions = { ...(await import("../hooks/use-conventions")) };
mock.module("@/features/scope/components", () => ({
  ...actualScope,
  ScopePage: (props: { description: string; children: (ready: ReadyScope) => ReactNode }) => {
    description = props.description;
    return props.children(ready);
  },
}));
mock.module("next/navigation", () => ({
  ...actualNavigation,
  useRouter: () => ({ push: () => undefined }),
  useSearchParams: () => new URLSearchParams(url),
}));
mock.module("@/features/versions/hooks/use-draft-session", () => ({
  ...actualSession,
  useDraftSession: () => ({}),
}));
mock.module("@/features/versions/hooks/use-change-write", () => ({
  ...actualWrite,
  useEditSource: () => source,
}));
mock.module("../hooks/use-conventions", () => ({
  ...actualConventions,
  useConventions: (versionIds: readonly string[]) => {
    askedVersions = versionIds;
    return {
      data: {
        data: [
          {
            id: "c-1",
            versionId: "v-1",
            path: "backend/03-service-cqrs-convention.md",
            title: "CQRS",
            sizeBytes: 1,
          },
        ],
      },
      error: null,
      refetch: async () => undefined,
    };
  },
}));
afterAll(() => {
  mock.module("@/features/scope/components", () => actualScope);
  mock.module("next/navigation", () => actualNavigation);
  mock.module("@/features/versions/hooks/use-draft-session", () => actualSession);
  mock.module("@/features/versions/hooks/use-change-write", () => actualWrite);
  mock.module("../hooks/use-conventions", () => actualConventions);
});

const { ConventionsPage } = await import("./conventions-page");

const messages = { ...sharedMessages, ...appMessages };

/** A static render inside the app's real English messages, as its provider gives them. */
function markup(node: ReactElement): string {
  return renderToStaticMarkup(
    <NextIntlClientProvider locale="en" messages={messages} timeZone="UTC">
      {node}
    </NextIntlClientProvider>
  );
}

function render(scope: ReadyScope, open = ALL_OPEN): string {
  ready = scope;
  if (scope.scope.kind === "PACK") source = { kind: "single", packId: "p-1", current: null };
  return markup(
    <NuqsTestingAdapter searchParams={open === "" ? "" : `?open=${open}`}>
      <ConventionsPage />
    </NuqsTestingAdapter>
  );
}

describe("ConventionsPage", () => {
  test("every folder starts closed: one toggle row per skill and the old location, with no docs", () => {
    const html = render(PACK, "");
    // Three area toggles and the toolbar's closed filter menu.
    expect(html.match(/aria-expanded="false"/g)?.length).toBe(4);
    expect(html).not.toContain('aria-expanded="true"');
    expect(html).toContain("backend-persistence</span>");
    expect(html).toContain("frontend-ui</span>");
    expect(html).toContain(`${OLD_LABEL}</span>`);
    expect(html).not.toContain("08-shadcn/</span>");
    expect(html).not.toContain("62-flyway");
    expect(html).not.toContain("_index.md");
    expect(html).toContain(`aria-label="New file in ${FLYWAY_KEY}/"`);
  });

  test("the open parameter opens only the folders it names", () => {
    const html = render(PACK, UI_KEY);
    expect(html.match(/aria-expanded="true"/g)?.length).toBe(1);
    expect(html).toContain("10-table-convention.md");
    expect(html).toContain("08-shadcn/</span>");
    expect(html).not.toContain("cli.md");
    expect(html).not.toContain("62-flyway");
    expect(html).not.toContain("03-service-cqrs");
  });

  test("an old folder key opens nothing", () => {
    const html = render(PACK, "backend");
    expect(html).not.toContain('aria-expanded="true"');
    expect(html).not.toContain("03-service-cqrs");
  });

  test("the docs are one table: skills by name, nested folders below, then the old location", () => {
    const html = render(PACK);
    expect(html).toContain('aria-label="Convention docs"');
    const order = [
      "backend-persistence</span>",
      "62-flyway-migration-convention.md",
      "frontend-ui</span>",
      "10-table-convention.md",
      "08-shadcn/</span>",
      "cli.md",
      `${OLD_LABEL}</span>`,
      "_index.md",
      "backend/</span>",
      "03-service-cqrs",
      "security/</span>",
      "01-secrets.md",
    ].map((text: string) => html.indexOf(text));
    expect(order.every((at: number) => at !== -1)).toBe(true);
    expect([...order].sort((a: number, b: number) => a - b)).toEqual(order);
    expect(html).not.toContain(".agents/rules/a.md");
    expect(html).not.toContain("SKILL.md");
  });

  test("a row links to the doc's own page, keeping the scope but not the open panel", () => {
    const html = render(PACK);
    expect(html).toContain(
      `href="/conventions/${encodeURIComponent(CQRS.path)}?scope=pack%3Ap-1&amp;inherited=true"`
    );
    expect(html).toContain(
      `href="/conventions/${encodeURIComponent(FLYWAY.path)}?scope=pack%3Ap-1&amp;inherited=true"`
    );
  });

  test("an old doc shows its frontmatter title, a reference the title of its file name", () => {
    const html = render(PACK);
    expect(html).toContain(">CQRS</td>");
    expect(html).toContain(">Flyway migration convention</td>");
    expect(html).toContain(">Cli</td>");
  });

  test("an inherited doc names its pack; the pack's own doc names none", () => {
    const html = render(PACK);
    expect(html).toContain('href="/packs?pack=p-org"');
    expect(html).not.toContain('href="/packs?pack=p-1"');
    expect(html).toContain(">This pack<");
  });

  test("a pack offers New convention and one per skill folder, none in the old location; a repository's release offers none", () => {
    const pack = render(PACK);
    expect(pack).toContain("New convention");
    expect(pack).toContain(`aria-label="New file in ${FLYWAY_KEY}/"`);
    expect(pack).toContain(`aria-label="New file in ${UI_KEY}/08-shadcn/"`);
    expect(pack).not.toContain('aria-label="New file in docs/private/conventions/');
    const repository = render(REPOSITORY);
    expect(repository).not.toContain("New convention");
    expect(repository).not.toContain("New file in");
    expect(repository).not.toContain('title="Filter"');
    expect(repository).toContain('href="/packs?pack=p-1"');
  });

  test("with references only, there is no old location and no convention list is asked for", () => {
    const html = render(packWith([FLYWAY, TABLE, SHADCN, SKILL, RULE]));
    expect(html).toContain("backend-persistence</span>");
    expect(html).toContain("62-flyway-migration-convention.md");
    expect(html).not.toContain(OLD_LABEL);
    expect(askedVersions).toEqual([]);
  });

  test("with old docs only, the old location lists them and offers no folder a new doc", () => {
    const html = render(packWith([INDEX, CQRS, SECURITY, RULE]));
    expect(html).toContain(`${OLD_LABEL}</span>`);
    expect(html).toContain(">CQRS</td>");
    expect(html).toContain("New convention");
    expect(html).not.toContain("New file in");
    expect([...(askedVersions ?? [])].sort()).toEqual(["v-1", "v-org"]);
  });

  test("a scope with neither references nor old docs shows the empty state", () => {
    const html = render(packWith([RULE, SKILL]));
    expect(html).toContain("No convention docs yet");
    expect(html).not.toContain('aria-label="Convention docs"');
  });

  /** The description keeps its final wording; it and the old area label have no em dash. */
  test("the heading's description is the final copy, and no text has an em dash", () => {
    render(PACK);
    expect(description).toBe(
      "Each folder below is a skill. Inside it are the references that skill uses: these are our conventions. In your checkout they are in .agents/skills/<skill>/references/."
    );
    expect(description).not.toContain("\u2014");
    expect(OLD_LABEL).not.toContain("\u2014");
  });

  /** While another pack's change is open, no convention can be added, and the tip says why. */
  test("with a change of another pack open, New convention is disabled with the lock tip and no folder offers one", () => {
    ready = PACK;
    source = { kind: "locked", openPackName: "org" };
    const html = markup(
      <NuqsTestingAdapter searchParams={`?open=${ALL_OPEN}`}>
        <ConventionsPage />
      </NuqsTestingAdapter>
    );
    expect(html).toMatch(/<button[^>]*disabled=""[^>]*>[^]*?New convention<\/button>/);
    expect(html).toContain('aria-label="Why is this disabled?"');
    expect(html).not.toContain("New file in");
  });

  /** While the edit source loads, New convention stays disabled and shows no lock tip yet. */
  test("while the edit source loads, New convention is disabled and shows no lock tip", () => {
    ready = PACK;
    source = null;
    const html = markup(
      <NuqsTestingAdapter searchParams={`?open=${ALL_OPEN}`}>
        <ConventionsPage />
      </NuqsTestingAdapter>
    );
    expect(html).toMatch(/<button[^>]*disabled=""[^>]*>[^]*?New convention<\/button>/);
    expect(html).not.toContain("Why is this disabled?");
    expect(html).not.toContain("New file in");
  });
});
