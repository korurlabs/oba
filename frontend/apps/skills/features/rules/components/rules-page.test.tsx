import { afterAll, describe, expect, mock, test } from "bun:test";
import { NextIntlClientProvider } from "next-intl";
import type { ReactElement, ReactNode } from "react";
import { NuqsTestingAdapter } from "nuqs/adapters/testing";
import { renderToStaticMarkup } from "react-dom/server";

import { LOCALE, messages } from "@/lib/i18n/messages";
import type { GuardrailListResponse } from "@/features/guardrails/schemas";
import type { ReadyScope } from "@/features/scope/components";
import type { ScopeFile } from "@/features/scope/components/scope-files";
import type { EditSource } from "@/features/versions/hooks/use-change-write";

// The page frame, the rule rows and the edit source read through the query
// cache; the frame hands over a loaded scope in read mode, and the file
// table is real.
const RULE: ScopeFile = {
  path: ".agents/rules/11-backend-rules.md",
  mode: "FILE",
  sha256: null,
  size: null,
  target: null,
  alwaysOn: null,
  versionId: "v-1",
  ownerId: "p-1",
};
const INHERITED: ScopeFile = {
  ...RULE,
  path: ".agents/rules/org-rules.md",
  versionId: "v-org",
  ownerId: "p-org",
};
const OVERRIDING: ScopeFile = { ...RULE, path: ".agents/rules/core.md" };
const owner = (id: string, name: string) => ({
  id,
  name,
  parentPackId: null,
  currentVersionId: null,
  required: false,
  mountPaths: [],
  repositoryIds: [],
});
const READY = {
  files: [OVERRIDING, RULE, INHERITED],
  edit: null,
  origins: new Map(),
  effective: new Map([
    [
      INHERITED.path,
      {
        path: INHERITED.path,
        kind: "RULE",
        sourcePackId: "p-org",
        sourceVersionId: "v-org",
        own: false,
        locked: "REQUIRED",
        override: null,
      },
    ],
    [
      OVERRIDING.path,
      {
        path: OVERRIDING.path,
        kind: "RULE",
        sourcePackId: "p-1",
        sourceVersionId: "v-1",
        own: true,
        locked: null,
        override: {
          basePackId: "p-org",
          baseVersionId: "v-0",
          baseItemVersion: 4,
          parentVersionId: "v-org",
          parentItemVersion: 5,
          status: "PARENT_UPDATED",
        },
      },
    ],
  ]),
  inherited: true,
  inheritedFilter: { shown: true, onChange: () => undefined },
  owners: [owner("p-1", "village"), owner("p-org", "org")],
  release: null,
  scope: { kind: "PACK", packId: "p-1" },
} as unknown as ReadyScope;

// What the mocked frame hands the page, and the kind rows the mocked list read returns.
let ready: ReadyScope = READY;
let kindRows: unknown = null;
let kindError: Error | null = null;
let url = "scope=pack%3Ap-1&inherited=true";
let source: EditSource | null = { kind: "single", packId: "p-1", current: null };
type GuardrailsQuery = {
  data?: { data: GuardrailListResponse[] };
  error: Error | null;
  isPending: boolean;
};
let hookGuardrails: GuardrailsQuery = { data: { data: [] }, error: null, isPending: false };
let guardrailVersionIds: readonly string[] = [];
const owners = (READY as unknown as { owners: ReturnType<typeof owner>[] }).owners;

// Copies, not the namespaces: mock.module rewrites a loaded module in place, so the
// afterAll restore would otherwise put the mocks back for the files that run later.
const actualScope = { ...(await import("@/features/scope/components")) };
const actualNavigation = { ...(await import("next/navigation")) };
const actualSession = { ...(await import("@/features/versions/hooks/use-draft-session")) };
const actualWrite = { ...(await import("@/features/versions/hooks/use-change-write")) };
const actualGuardrails = { ...(await import("@/features/guardrails/hooks/use-guardrails")) };
const actualKinds = { ...(await import("../hooks/use-rule-kinds")) };
mock.module("@/features/scope/components", () => ({
  ...actualScope,
  ScopePage: ({ children }: { children: (ready: ReadyScope) => ReactNode }) => children(ready),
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
mock.module("@/features/guardrails/hooks/use-guardrails", () => ({
  ...actualGuardrails,
  useGuardrails: (versionIds: readonly string[]) => {
    guardrailVersionIds = versionIds;
    return { ...hookGuardrails, refetch: () => undefined };
  },
}));
mock.module("../hooks/use-rule-kinds", () => ({
  ...actualKinds,
  useRuleTabKind: () => ({ kind: kindRows, error: kindError, refetch: () => undefined }),
}));
afterAll(() => {
  mock.module("@/features/scope/components", () => actualScope);
  mock.module("next/navigation", () => actualNavigation);
  mock.module("@/features/versions/hooks/use-draft-session", () => actualSession);
  mock.module("@/features/versions/hooks/use-change-write", () => actualWrite);
  mock.module("@/features/guardrails/hooks/use-guardrails", () => actualGuardrails);
  mock.module("../hooks/use-rule-kinds", () => actualKinds);
});

const { RulesPage } = await import("./rules-page");

/** A static render inside the app's real English messages, as its provider gives them. */
function markup(node: ReactElement): string {
  return renderToStaticMarkup(
    <NextIntlClientProvider locale={LOCALE} messages={messages} timeZone="UTC">
      {node}
    </NextIntlClientProvider>
  );
}

function render(search = url): string {
  url = search;
  return markup(
    <NuqsTestingAdapter searchParams={search}>
      <RulesPage />
    </NuqsTestingAdapter>
  );
}

function reset() {
  ready = READY;
  kindRows = null;
  kindError = null;
  url = "scope=pack%3Ap-1&inherited=true";
  source = { kind: "single", packId: "p-1", current: null };
  hookGuardrails = { data: { data: [] }, error: null, isPending: false };
  guardrailVersionIds = [];
}

describe("RulesPage", () => {
  /** Each row opens its file's detail page and keeps the scope and the inherited setting. */
  test("each row links to its file's detail page, keeping the scope and inherited setting", () => {
    const html = markup(
      <NuqsTestingAdapter>
        <RulesPage />
      </NuqsTestingAdapter>
    );
    expect(html).toContain(
      `href="/rules/rules/${encodeURIComponent(RULE.path)}?scope=pack%3Ap-1&amp;inherited=true"`
    );
  });

  /** The inherited view names each file's pack, whether it overrides one, and its lock. */
  test("the inherited view names each file's pack, its override status and its lock", () => {
    const html = markup(
      <NuqsTestingAdapter>
        <RulesPage />
      </NuqsTestingAdapter>
    );
    expect(html).toContain("Overrides org");
    expect(html).toContain("Parent updated");
    expect(html).toContain('title="Required by org"');
    expect(html).toContain(">org</a>");
    expect(html).not.toContain('href="/packs?pack=p-1"');
  });

  test("the Rules tab leaves out guardrails, which the Guardrails pages list", () => {
    reset();
    const guardrail: ScopeFile = { ...INHERITED, path: ".agents/rules/guardrails/no-push.md" };
    ready = { ...READY, files: [...READY.files, guardrail] } as unknown as ReadyScope;
    const html = render();
    expect(html).toContain(".agents/rules/core.md");
    expect(html).not.toContain(guardrail.path);
    expect(html).toContain('Rules<span class="text-muted-foreground text-xs">3</span>');
    reset();
  });

  test("the list is a table of Path, Title, the tab's kind field and From, with no inline document or file badges", () => {
    reset();
    const html = render();
    for (const heading of ["Path", "Title", "Loaded", "Pack"]) {
      expect(html).toContain(`>${heading}</th>`);
    }
    expect(html).not.toContain("Links</");
    expect(html).not.toContain("History</");
    expect(html).not.toContain("Checks</");
    expect(html).not.toContain(">Executable<");
    expect(html).not.toContain(">Symlink<");
    expect(html).not.toContain(">Always on<");
  });

  test("a row shows the title and kind field of its kind row", () => {
    reset();
    kindRows = {
      tab: "rules",
      rows: [
        {
          id: "r-1",
          versionId: "v-1",
          path: "11-backend-rules.md",
          description: "Backend rules",
          paths: [],
          alwaysOn: true,
          conventions: [],
          sizeBytes: 2150,
        },
        {
          id: "r-2",
          versionId: "v-1",
          path: "core.md",
          description: null,
          paths: ["a/**", "b/**"],
          alwaysOn: false,
          conventions: [],
          sizeBytes: 5,
        },
      ],
    };
    const html = render();
    expect(html).toContain("Backend rules");
    expect(html).toContain("Always on, 2,150 bytes");
    expect(html).toContain("Applies to a/**, b/**");
  });

  test("Pack links the pack only on an inherited row of a pack scope", () => {
    reset();
    const html = render();
    expect(html.match(/href="\/packs\?pack=/g)).toHaveLength(1);
    expect(html).toContain(">org</a>");
    expect(html).toContain(">This pack<");
  });

  test("Pack links the pack of every row in a repository scope", () => {
    reset();
    ready = {
      ...READY,
      inheritedFilter: null,
      scope: { kind: "REPOSITORY", repositoryId: "r-1" },
    } as unknown as ReadyScope;
    const html = render("scope=repository%3Ar-1");
    expect(html.match(/href="\/packs\?pack=/g)).toHaveLength(3);
    expect(html).toContain(">village</a>");
  });

  test("no scope shows an always-on budget card, in read mode or while a draft is edited", () => {
    const budget = /budget|of \d[\d,]* bytes/i;
    reset();
    const pack = render();
    expect(pack).toContain(".agents/rules/core.md");
    expect(pack).not.toMatch(budget);

    ready = {
      ...READY,
      inheritedFilter: null,
      scope: { kind: "REPOSITORY", repositoryId: "r-1" },
    } as unknown as ReadyScope;
    const repository = render("scope=repository%3Ar-1");
    expect(repository).toContain(".agents/rules/core.md");
    expect(repository).not.toMatch(budget);

    ready = {
      ...READY,
      edit: { target: owners[0], draft: { id: "d-1" } },
    } as unknown as ReadyScope;
    const editing = render();
    expect(editing).toContain(".agents/rules/core.md");
    expect(editing).not.toMatch(budget);
    reset();
  });

  test("New rule shows in a pack scope and not in a repository scope", () => {
    reset();
    expect(render()).toContain("New rule");
    ready = {
      ...READY,
      inheritedFilter: null,
      scope: { kind: "REPOSITORY", repositoryId: "r-1" },
    } as unknown as ReadyScope;
    expect(render("scope=repository%3Ar-1")).not.toContain("New rule");
    reset();
  });

  test("the create button is labelled by the tab", () => {
    reset();
    const labels: Record<string, string> = {
      rules: "New rule",
      "agents-md": "New AGENTS.md",
      roles: "New role",
      subagents: "New subagent",
      workflows: "New workflow",
      templates: "New template",
      hooks: "New hook",
    };
    for (const [tab, label] of Object.entries(labels)) {
      const html = render(`scope=pack%3Ap-1&tab=${tab}`);
      expect(html).toContain(`${label}</button>`);
      for (const other of Object.values(labels)) {
        if (other !== label) expect(html).not.toContain(`${other}</button>`);
      }
    }
    reset();
  });

  test("the toolbar has the filter and search, a repository scope has neither the filter nor New", () => {
    reset();
    const pack = render();
    expect(pack).toContain('title="Filter"');
    expect(pack).toContain('aria-label="Search files"');
    ready = {
      ...READY,
      inheritedFilter: null,
      scope: { kind: "REPOSITORY", repositoryId: "r-1" },
    } as unknown as ReadyScope;
    const repository = render("scope=repository%3Ar-1");
    expect(repository).not.toContain('title="Filter"');
    expect(repository).toContain('aria-label="Search files"');
    reset();
  });

  test("no count line and no source line render", () => {
    reset();
    const html = render();
    expect(html).not.toMatch(/\d+ (rules?|files?)\./);
    expect(html).not.toContain("Pack village: version");
    expect(html).not.toContain("Show inherited");
    reset();
  });

  test("New rule is disabled with the lock tip while a change of another pack is open", () => {
    reset();
    source = { kind: "locked", openPackName: "org" };
    const html = render();
    expect(html).toMatch(/<button[^>]*disabled=""[^>]*>[^]*?New rule<\/button>/);
    expect(html).toContain('aria-label="Why is this disabled?"');
    reset();
  });

  test("New rule is enabled with no lock tip on a one-edit or an open-change source, disabled while the source loads", () => {
    reset();
    const enabled = /<button(?![^>]*disabled="")[^>]*>[^]*?New rule<\/button>/;
    const html = render();
    expect(html).toMatch(enabled);
    expect(html).not.toContain("Why is this disabled?");
    source = { kind: "change", draft: { id: "d-1", packId: "p-1" } as never };
    expect(render()).toMatch(enabled);
    source = null;
    expect(render()).toMatch(/<button[^>]*disabled=""[^>]*>[^]*?New rule<\/button>/);
    reset();
  });

  test("a mounted pack's Hooks tab has the note instead of New rule", () => {
    reset();
    ready = {
      ...READY,
      owners: [{ ...owners[0], mountPaths: ["projects/kagi"] }, owners[1]],
    } as unknown as ReadyScope;
    const hooks = render("scope=pack%3Ap-1&tab=hooks");
    expect(hooks).toContain("A pack mounted in a folder cannot add hooks");
    expect(hooks).not.toContain("New rule");
    expect(render("scope=pack%3Ap-1&tab=rules")).toContain("New rule");
    reset();
  });

  test("a tab without files shows the empty text", () => {
    reset();
    const html = render("scope=pack%3Ap-1&tab=roles");
    expect(html).toContain("This scope delivers no roles.");
    expect(html).not.toContain("<table");
  });

  test("a failed kind list shows the load error and the rows still list by path", () => {
    reset();
    kindError = new Error("boom");
    const html = render();
    expect(html).toContain("Could not load the rules");
    expect(html).toContain(RULE.path);
    reset();
  });

  describe("the Hooks tab", () => {
    const SCRIPT = (name: string): ScopeFile => ({
      ...RULE,
      path: `.agents/hooks/${name}`,
      mode: "EXECUTABLE",
    });
    const GUARD = (name: string, versionId = "v-1"): ScopeFile => ({
      ...RULE,
      path: `.agents/rules/guardrails/${name}.md`,
      versionId,
    });
    const hook = (
      name: string,
      overrides: Partial<GuardrailListResponse> = {}
    ): GuardrailListResponse => ({
      id: `g-${name}`,
      versionId: "v-1",
      path: `${name}.md`,
      name,
      category: "SECURITY",
      description: null,
      type: "HOOK",
      guardType: null,
      decision: null,
      patterns: [],
      event: "PRE_TOOL_USE",
      matcher: "Bash",
      script: `${name}.sh`,
      providers: ["CLAUDE_CODE", "CODEX"],
      sizeBytes: 10,
      ...overrides,
    });
    const HOOKS_URL = "scope=pack%3Ap-1&tab=hooks";

    function withHooks(files: ScopeFile[], guardrails: GuardrailListResponse[]): string {
      ready = { ...READY, files } as unknown as ReadyScope;
      hookGuardrails = { data: { data: guardrails }, error: null, isPending: false };
      return render(HOOKS_URL);
    }

    test("lists the hook guardrails in the four columns, in session order", () => {
      reset();
      const html = withHooks(
        [GUARD("attribution"), GUARD("greet"), GUARD("no-push"), SCRIPT("attribution.sh")],
        [
          hook("attribution"),
          hook("greet", { event: "SESSION_START", matcher: null, providers: ["CLAUDE_CODE"] }),
          hook("no-push", {
            type: "PERMISSION",
            guardType: "COMMAND",
            decision: "DENY",
            patterns: ["git push *"],
            event: null,
            matcher: null,
            script: null,
            providers: [],
          }),
        ]
      );
      reset();
      const headers = [...html.matchAll(/<th[^>]*>([^<]*)<\/th>/g)].map((match) => match[1]);
      expect(headers).toEqual([
        "Technical name",
        "When this happens",
        "Skills app runs",
        "Provider",
      ]);
      expect(html).toContain(">SessionStart<");
      expect(html).toContain(">PreToolUse: Bash<");
      expect(html.indexOf(">SessionStart<")).toBeLessThan(html.indexOf(">PreToolUse: Bash<"));
      expect(html).toContain(">When a session starts<");
      expect(html).toContain(">Before the agent runs a shell command<");
      expect(html).toContain(">Claude Code only<");
      expect(html).toContain(">Claude Code, Codex<");
      expect(html).not.toContain("no-push");
      expect(html).not.toContain(">Events</th>");
      expect(html).not.toContain("Not registered");
    });

    test("a row opens the guardrail below Hooks; Skills runs links the script the scope holds", () => {
      reset();
      const html = withHooks(
        [GUARD("attribution"), GUARD("greet"), SCRIPT("attribution.sh")],
        [hook("attribution"), hook("greet", { event: "STOP", matcher: null })]
      );
      reset();
      expect(html).toContain(
        `href="/guardrails/hooks/${encodeURIComponent(".agents/rules/guardrails/attribution.md")}?scope=pack%3Ap-1"`
      );
      expect(html).toContain(
        `href="/rules/hooks/${encodeURIComponent(".agents/hooks/attribution.sh")}?scope=pack%3Ap-1"`
      );
      expect(html).toContain(">greet.sh</span>");
      expect(html).not.toContain(encodeURIComponent(".agents/hooks/greet.sh"));
    });

    test("an overridden parent guardrail of another version is not listed", () => {
      reset();
      const html = withHooks(
        [GUARD("attribution", "v-1")],
        [hook("attribution", { versionId: "v-org", matcher: "Read" })]
      );
      reset();
      expect(html).not.toContain("PreToolUse: Read");
      expect(html).toContain("No hooks yet");
    });

    test("scripts no hook guardrail runs are listed under the table, hidden when none", () => {
      reset();
      const listed = withHooks(
        [GUARD("attribution"), SCRIPT("attribution.sh"), SCRIPT("notify.sh")],
        [hook("attribution")]
      );
      const none = withHooks(
        [GUARD("attribution"), SCRIPT("attribution.sh")],
        [hook("attribution")]
      );
      reset();
      expect(listed).toContain("Scripts no hook guardrail runs:");
      expect(listed).toContain(">.agents/hooks/notify.sh</a>");
      expect(listed).not.toContain(">.agents/hooks/attribution.sh</a>");
      expect(none).not.toContain("Scripts no hook guardrail runs:");
    });

    test("reads the guardrails of the versions of the scope's guardrail files", () => {
      reset();
      withHooks([GUARD("a", "v-1"), GUARD("b", "v-org"), SCRIPT("a.sh")], []);
      const read = [...guardrailVersionIds];
      reset();
      expect(read).toEqual(["v-1", "v-org"]);
    });

    test("loading shows a skeleton, a failed load says so with a retry, none says No hooks yet", () => {
      reset();
      ready = { ...READY, files: [GUARD("a"), SCRIPT("a.sh")] } as unknown as ReadyScope;
      hookGuardrails = { error: null, isPending: true };
      const loading = render(HOOKS_URL);
      hookGuardrails = { error: new Error("boom"), isPending: false };
      const failed = render(HOOKS_URL);
      const empty = withHooks([SCRIPT("a.sh")], []);
      reset();
      expect(loading).toContain('aria-label="Loading hook guardrails"');
      expect(failed).toContain("Could not load the hook guardrails");
      expect(failed).toContain("Try again");
      expect(empty).toContain("No hooks yet");
      expect(empty).toContain(">.agents/hooks/a.sh</a>");
    });

    test("over 20 versions shows the paths-only note and the scripts", () => {
      reset();
      const files = Array.from({ length: 21 }, (_, index: number) =>
        GUARD(`g${index}`, `v-${index}`)
      );
      const html = withHooks([...files, SCRIPT("a.sh")], []);
      reset();
      expect(html).toContain("more than 20 versions");
      expect(html).toContain(">.agents/hooks/a.sh</a>");
      expect(html).not.toContain("<table");
    });

    test("the tab count stays the number of hook scripts", () => {
      reset();
      const html = withHooks(
        [GUARD("a"), GUARD("b"), SCRIPT("a.sh")],
        [hook("a"), hook("b", { script: "a.sh" })]
      );
      reset();
      expect(html).toMatch(/Hooks<span[^>]*>1<\/span>/);
    });
  });
});
