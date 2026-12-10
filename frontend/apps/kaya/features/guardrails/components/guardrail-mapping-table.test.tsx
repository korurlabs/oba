import { afterAll, describe, expect, mock, test } from "bun:test";
import { NextIntlClientProvider } from "next-intl";
import type { ReactElement } from "react";
import { renderToStaticMarkup } from "react-dom/server";

import { LOCALE, messages } from "@/lib/i18n/messages";
import type { ScopeFile } from "@/features/scope/components/scope-files";

import type { GuardrailListResponse, GuardrailPatternMapping } from "../schemas";

const FILE: ScopeFile = {
  path: ".agents/rules/guardrails/no-push.md",
  mode: "FILE",
  sha256: null,
  size: null,
  target: null,
  alwaysOn: null,
  versionId: "v-1",
  ownerId: "p-1",
};
const PARSED: GuardrailListResponse = {
  id: "g-1",
  versionId: "v-1",
  path: "no-push.md",
  name: "no-push",
  category: "SECURITY",
  description: null,
  type: "PERMISSION",
  guardType: "COMMAND",
  decision: "DENY",
  patterns: ["git push *", "**/.env"],
  event: null,
  matcher: null,
  script: null,
  providers: [],
  sizeBytes: 10,
};
const MAPPINGS: GuardrailPatternMapping[] = [
  {
    pattern: "git push *",
    claudeCode: {
      entries: ["Bash(git push *)"],
      file: ".claude/settings.json",
      section: "permissions.deny",
      reason: null,
    },
    codex: {
      entries: ['prefix_rule(pattern=["git","push"], decision="forbidden")'],
      file: ".codex/rules/permissions.rules",
      section: null,
      reason: null,
    },
  },
  {
    pattern: "**/.env",
    claudeCode: {
      entries: ["Read(**/.env)", "Edit(**/.env)"],
      file: ".claude/settings.json",
      section: "permissions.deny",
      reason: null,
    },
    codex: {
      entries: [],
      file: null,
      section: null,
      reason: "Codex limits files by sandbox profile in config.toml",
    },
  },
];

type Query<T> = { data?: { data: T }; error: Error | null };
let list: Query<GuardrailListResponse[]> = { data: { data: [PARSED] }, error: null };
let detail: Query<{ mappings: GuardrailPatternMapping[] }> = {
  data: { data: { mappings: MAPPINGS } },
  error: null,
};

// A copy, not the namespace: mock.module rewrites a loaded module in place.
const actual = { ...(await import("../hooks/use-guardrails")) };
mock.module("../hooks/use-guardrails", () => ({
  ...actual,
  useGuardrails: () => ({ ...list, refetch: () => undefined }),
  useGuardrail: () => ({ ...detail, refetch: () => undefined }),
}));
afterAll(() => {
  mock.module("../hooks/use-guardrails", () => actual);
});

const { GuardrailMappingTable } = await import("./guardrail-mapping-table");

/** A static render inside the app's real English messages, as its provider gives them. */
function markup(node: ReactElement): string {
  return renderToStaticMarkup(
    <NextIntlClientProvider locale={LOCALE} messages={messages} timeZone="UTC">
      {node}
    </NextIntlClientProvider>
  );
}

const render = () => markup(<GuardrailMappingTable file={FILE} />);

function reset() {
  list = { data: { data: [PARSED] }, error: null };
  detail = { data: { data: { mappings: MAPPINGS } }, error: null };
}

describe("GuardrailMappingTable", () => {
  test("one row per pattern: the pattern, then Claude Code, then Codex", () => {
    const html = render();
    expect(html).toMatch(/>Pattern<\/th>.*>Claude Code<\/th>.*>Codex<\/th>/);
    expect(html.match(/<tr[^>]*align-top/g)).toHaveLength(2);
    expect(html).toMatch(
      /git push \*<\/code>.*Bash\(git push \*\)<\/code>.*permissions\.deny.*prefix_rule\(pattern=\[&quot;git&quot;,&quot;push&quot;\], decision=&quot;forbidden&quot;\)<\/code>.*\.codex\/rules\/permissions\.rules/
    );
    expect(html).toContain("Read(**/.env)");
    expect(html).toContain("Edit(**/.env)");
  });

  test("a pattern a provider cannot express says Not mapped with the reason", () => {
    const html = render();
    expect(html).toContain("Not mapped");
    expect(html).toContain("Codex limits files by sandbox profile in config.toml");
  });

  test("no mappings yet shows the empty state, not a table", () => {
    detail = { data: { data: { mappings: [] } }, error: null };
    const html = render();
    reset();
    expect(html).toContain("No provider mappings yet");
    expect(html).not.toContain("<table");
  });

  test("a guardrail the server has not parsed asks for a save", () => {
    list = { data: { data: [] }, error: null };
    const html = render();
    reset();
    expect(html).toContain("Save the guardrail to see what each provider gets.");
  });

  test("loading shows a skeleton and a failed load offers a retry", () => {
    list = { error: null };
    const loading = render();
    list = { error: new Error("boom") };
    const failedList = render();
    reset();
    detail = { error: new Error("boom") };
    const failedDetail = render();
    reset();
    expect(loading).toContain('aria-busy="true"');
    expect(failedList).toContain("Could not load what each provider gets");
    expect(failedList).toContain("Try again");
    expect(failedDetail).toContain("Could not load what each provider gets");
  });
});
