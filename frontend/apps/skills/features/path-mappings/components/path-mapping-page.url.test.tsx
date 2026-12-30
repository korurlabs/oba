import { afterAll, describe, expect, mock, test } from "bun:test";
import { NextIntlClientProvider } from "next-intl";
import { NuqsTestingAdapter } from "nuqs/adapters/testing";
import { renderToStaticMarkup } from "react-dom/server";

import sharedMessages from "@oba/shared/locales/en";
import appMessages from "@/locales/en.json";

import { PROVIDER_COMPARISON_ROWS } from "../schemas/provider-comparison.fixture";

// The scope and the comparison read through the query cache; the frame hands
// over no scope and the rows, and the table, the toolbar and the filters are real.
const actualScope = { ...(await import("@/features/scope/hooks/use-scope")) };
const actualContent = { ...(await import("@/features/scope/hooks/use-scope-content")) };
const actualTree = { ...(await import("@/features/scope/components/pack-tree")) };
const actualComparison = { ...(await import("../hooks/use-provider-comparison")) };
mock.module("@/features/scope/hooks/use-scope", () => ({
  ...actualScope,
  useScope: () => ({
    scope: null,
    options: { repositories: [], packs: [] },
    owners: [],
    release: null,
    setScope: () => undefined,
    loading: false,
    error: null,
    retry: () => undefined,
  }),
}));
mock.module("@/features/scope/hooks/use-scope-content", () => ({
  ...actualContent,
  useScopeContent: () => ({ status: "empty", reason: "no-release" }),
}));
mock.module("@/features/scope/components/pack-tree", () => ({
  ...actualTree,
  PackTree: () => null,
}));
mock.module("../hooks/use-provider-comparison", () => ({
  ...actualComparison,
  useProviderComparison: () => ({
    data: { data: PROVIDER_COMPARISON_ROWS },
    error: null,
    isPending: false,
    refetch: () => undefined,
  }),
}));
afterAll(() => {
  mock.module("@/features/scope/hooks/use-scope", () => actualScope);
  mock.module("@/features/scope/hooks/use-scope-content", () => actualContent);
  mock.module("@/features/scope/components/pack-tree", () => actualTree);
  mock.module("../hooks/use-provider-comparison", () => actualComparison);
});

const { PathMappingPage } = await import("./path-mapping-page");

const messages = { ...sharedMessages, ...appMessages };

/** The page at the given URL, inside the app's real English messages, as its provider gives them. */
function render(search: string): string {
  return renderToStaticMarkup(
    <NextIntlClientProvider locale="en" messages={messages} timeZone="UTC">
      <NuqsTestingAdapter searchParams={search}>
        <PathMappingPage />
      </NuqsTestingAdapter>
    </NextIntlClientProvider>
  );
}

function bodyRows(html: string): number {
  const body = html.slice(html.indexOf("<tbody"), html.indexOf("</tbody>"));
  return (body.match(/<tr/g) ?? []).length;
}

describe("PathMappingPage filters from the URL", () => {
  test("no parameter shows every source with Claude Code and Codex", () => {
    const html = render("");
    expect(bodyRows(html)).toBe(PROVIDER_COMPARISON_ROWS.length);
    expect(html).toContain(">Codex<");
    expect(html).not.toContain(">Cursor<");
    expect(html).not.toContain('role="tab"');
  });

  test("providers=CURSOR adds the Cursor column", () => {
    const html = render("providers=CURSOR");
    expect(html).toContain("Cursor");
  });

  test("providers=CURSOR,GEMINI_CLI replaces the default pair with those two", () => {
    const html = render("providers=CURSOR,GEMINI_CLI");
    expect(html).toContain("Gemini CLI");
    expect(html).not.toContain(">Claude Code<");
  });

  test("kinds=HOOK keeps only the hook rows", () => {
    const html = render("kinds=HOOK");
    expect(bodyRows(html)).toBe(1);
    expect(html).toContain(".agents/hooks/");
  });

  test("delivery=GENERATED keeps the rows a shown provider gets generated", () => {
    const expected = PROVIDER_COMPARISON_ROWS.filter((row) =>
      row.providers.some(
        (cell) => cell.delivery === "GENERATED" && ["CLAUDE_CODE", "CODEX"].includes(cell.provider)
      )
    ).length;
    expect(expected).toBeGreaterThan(0);
    expect(bodyRows(render("delivery=GENERATED"))).toBe(expected);
  });

  test("diff=true drops the rows where Claude Code and Codex agree", () => {
    const html = render("diff=true");
    expect(html).toContain('aria-pressed="true"');
    expect(html).not.toContain(".agents/AGENTS.md");
    expect(html).toContain(".agents/rules/");
  });

  test("diff=true with one provider is ignored and the toggle is disabled", () => {
    const html = render("diff=true&providers=CODEX");
    expect(bodyRows(html)).toBe(PROVIDER_COMPARISON_ROWS.length);
    expect(html).toMatch(/ disabled=""/);
  });

  test("search keeps the sources that match, ignoring case", () => {
    const html = render("search=HOOKS");
    expect(bodyRows(html)).toBe(3);
    expect(html).toContain('value="HOOKS"');
  });

  test("a search that matches nothing offers to clear the filters", () => {
    const html = render("search=zzz&kinds=RULE");
    expect(html).toContain("No source matches");
    expect(html).toContain("Clear filters");
  });

  test("an unknown value in the URL is ignored", () => {
    const html = render("providers=BOGUS&kinds=NOPE");
    expect(bodyRows(html)).toBe(PROVIDER_COMPARISON_ROWS.length);
    expect(html).not.toContain(">Cursor<");
  });
});
