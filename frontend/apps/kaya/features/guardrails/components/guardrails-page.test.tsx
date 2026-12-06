import { afterAll, describe, expect, mock, test } from "bun:test";
import type { ReactNode } from "react";
import { NuqsTestingAdapter } from "nuqs/adapters/testing";
import { renderToStaticMarkup } from "react-dom/server";

import type { ReadyScope } from "@/features/scope/components";
import type { ScopeFile } from "@/features/scope/components/scope-files";
import type { EditSource } from "@/features/versions/hooks/use-change-write";

import type { GuardrailListResponse } from "../schemas";

// The frame hands over a loaded scope in read mode with one plain rule and
// one inherited guardrail.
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
const GUARDRAIL: ScopeFile = {
  ...RULE,
  path: ".agents/rules/guardrails/no-push.md",
  versionId: "v-org",
  ownerId: "p-org",
};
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
  files: [RULE, GUARDRAIL],
  edit: null,
  origins: new Map(),
  effective: new Map([
    [
      GUARDRAIL.path,
      {
        path: GUARDRAIL.path,
        kind: "GUARDRAIL",
        sourcePackId: "p-org",
        sourceVersionId: "v-org",
        own: false,
        locked: "GUARDRAIL",
        override: null,
      },
    ],
  ]),
  inherited: true,
  inheritedFilter: { shown: true, onChange: () => undefined },
  owners: [owner("p-1", "village"), owner("p-org", "org")],
  release: null,
  scope: { kind: "PACK", packId: "p-1" },
} as unknown as ReadyScope;

const PARSED: GuardrailListResponse = {
  id: "g-1",
  versionId: "v-org",
  path: "no-push.md",
  name: "no-push",
  category: "SECURITY",
  description: "Agents never push.",
  type: "PERMISSION",
  guardType: "COMMAND",
  decision: "DENY",
  patterns: ["git push *", "a", "b", "c", "d", "e", "f"],
  event: null,
  matcher: null,
  script: null,
  sizeBytes: 100,
};
let guardrails: {
  data?: { data: GuardrailListResponse[] };
  error: Error | null;
  isPending: boolean;
} = { data: { data: [PARSED] }, error: null, isPending: false };

// Copies, not the namespaces: mock.module rewrites a loaded module in place, so the
// afterAll restore would otherwise put the mocks back for the files that run later.
const actualScope = { ...(await import("@/features/scope/components")) };
let source: EditSource | null = { kind: "single", packId: "p-1", current: null };
const actualGuardrails = { ...(await import("../hooks/use-guardrails")) };
const actualNavigation = { ...(await import("next/navigation")) };
const actualSession = { ...(await import("@/features/versions/hooks/use-draft-session")) };
const actualWrite = { ...(await import("@/features/versions/hooks/use-change-write")) };
mock.module("@/features/scope/components", () => ({
  ...actualScope,
  ScopePage: ({ children }: { children: (ready: ReadyScope) => ReactNode }) => children(READY),
}));
mock.module("../hooks/use-guardrails", () => ({
  ...actualGuardrails,
  useGuardrails: () => ({ ...guardrails, refetch: () => undefined }),
}));
mock.module("next/navigation", () => ({
  ...actualNavigation,
  useRouter: () => ({ push: () => undefined }),
  useSearchParams: () => new URLSearchParams(),
}));
mock.module("@/features/versions/hooks/use-draft-session", () => ({
  ...actualSession,
  useDraftSession: () => ({}),
}));
mock.module("@/features/versions/hooks/use-change-write", () => ({
  ...actualWrite,
  useEditSource: () => source,
}));
afterAll(() => {
  mock.module("next/navigation", () => actualNavigation);
  mock.module("@/features/versions/hooks/use-draft-session", () => actualSession);
  mock.module("@/features/versions/hooks/use-change-write", () => actualWrite);
  mock.module("@/features/scope/components", () => actualScope);
  mock.module("../hooks/use-guardrails", () => actualGuardrails);
});

const { GuardrailsPage } = await import("./guardrails-page");

describe("GuardrailsPage", () => {
  test("lists only the guardrails as cards, with the lock and the pack of an inherited one", () => {
    const html = renderToStaticMarkup(
      <NuqsTestingAdapter>
        <GuardrailsPage />
      </NuqsTestingAdapter>
    );
    expect(html).toContain('aria-label="Guardrails"');
    expect(html).toContain(GUARDRAIL.path);
    expect(html).not.toContain(RULE.path);
    expect(html).toContain('title="Guardrail, set by org"');
    expect(html).toContain("from pack org");
    expect(html).not.toContain("<table");
  });

  test("a card shows type, guard type, decision and at most 5 patterns as written, never a provider spelling", () => {
    const html = renderToStaticMarkup(
      <NuqsTestingAdapter>
        <GuardrailsPage />
      </NuqsTestingAdapter>
    );
    expect(html).toContain(">no-push<");
    expect(html).toContain("Agents never push.");
    expect(html).toContain(">Permission<");
    expect(html).toContain(">Command<");
    expect(html).toContain(">Deny<");
    expect(html).toContain("<code");
    expect(html).toContain(">git push *</code>");
    expect(html).toContain(">d</code>");
    expect(html).not.toContain(">e</code>");
    expect(html).toContain("+2 more");
    expect(html).not.toContain("Bash(");
  });

  test("a hook card shows its event, matcher and script", () => {
    guardrails = {
      data: {
        data: [
          {
            ...PARSED,
            type: "HOOK",
            guardType: null,
            decision: null,
            patterns: [],
            event: "PRE_TOOL_USE",
            matcher: null,
            script: "pre-bash-attribution.sh",
          },
        ],
      },
      error: null,
      isPending: false,
    };
    const html = renderToStaticMarkup(
      <NuqsTestingAdapter>
        <GuardrailsPage />
      </NuqsTestingAdapter>
    );
    guardrails = { data: { data: [PARSED] }, error: null, isPending: false };
    expect(html).toContain(">Hook<");
    expect(html).toContain(">PreToolUse<");
    expect(html).toContain(">every tool<");
    expect(html).toContain(">pre-bash-attribution.sh<");
  });

  test("the type filter offers All, Permission and Hook, and Hook hides a permission", () => {
    const all = renderToStaticMarkup(
      <NuqsTestingAdapter>
        <GuardrailsPage />
      </NuqsTestingAdapter>
    );
    expect(all).toContain('aria-label="Guardrail type"');
    expect(all).toContain(">All<");
    const hooks = renderToStaticMarkup(
      <NuqsTestingAdapter searchParams="?type=HOOK">
        <GuardrailsPage />
      </NuqsTestingAdapter>
    );
    expect(hooks).not.toContain(">no-push<");
    expect(hooks).toContain("No guardrail matches");
  });

  test("loading shows the outline and a failed load says so with a retry", () => {
    guardrails = { error: null, isPending: true };
    const loading = renderToStaticMarkup(
      <NuqsTestingAdapter>
        <GuardrailsPage />
      </NuqsTestingAdapter>
    );
    guardrails = { error: new Error("boom"), isPending: false };
    const failed = renderToStaticMarkup(
      <NuqsTestingAdapter>
        <GuardrailsPage />
      </NuqsTestingAdapter>
    );
    guardrails = { data: { data: [PARSED] }, error: null, isPending: false };
    expect(loading).toContain('aria-label="Loading guardrails"');
    expect(failed).toContain("Could not load the guardrails");
    expect(failed).toContain("Try again");
  });

  test("a card links to the guardrail's own page", () => {
    const html = renderToStaticMarkup(
      <NuqsTestingAdapter>
        <GuardrailsPage />
      </NuqsTestingAdapter>
    );
    expect(html).toContain(`href="/guardrails/${encodeURIComponent(GUARDRAIL.path)}"`);
  });

  test("a pack scope offers New guardrail with its explanation in the button's tooltip, not a separate InfoTip", () => {
    const html = renderToStaticMarkup(
      <NuqsTestingAdapter>
        <GuardrailsPage />
      </NuqsTestingAdapter>
    );
    expect(html).toContain("New guardrail");
    expect(html).not.toContain('aria-label="What is a guardrail?"');
    expect(html).toContain('title="Filter"');
  });

  test("New guardrail is disabled with the lock tip while a change of another pack is open", () => {
    source = { kind: "locked", openPackName: "org" };
    const html = renderToStaticMarkup(
      <NuqsTestingAdapter>
        <GuardrailsPage />
      </NuqsTestingAdapter>
    );
    source = { kind: "single", packId: "p-1", current: null };
    expect(html).toMatch(/<button[^>]*disabled=""[^>]*>[^]*?New guardrail<\/button>/);
    expect(html).toContain('aria-label="Why is this disabled?"');
  });
});
