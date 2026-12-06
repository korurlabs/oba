import { describe, expect, test } from "bun:test";

import { PROVIDER_COMPARISON_ROWS } from "../schemas/provider-comparison.fixture";
import {
  filterComparisonRows,
  shownProviders,
  type ComparisonFilters,
} from "./provider-comparison";

const NONE: ComparisonFilters = { providers: [], kinds: [], delivery: [], diff: false, search: "" };

function sources(filters: Partial<ComparisonFilters>): string[] {
  return filterComparisonRows(PROVIDER_COMPARISON_ROWS, { ...NONE, ...filters }).map(
    (row) => row.source
  );
}

describe("shownProviders", () => {
  test("shows Claude Code and Codex by default and keeps the server's order", () => {
    expect(shownProviders([])).toEqual(["CLAUDE_CODE", "CODEX"]);
    expect(shownProviders(["GEMINI_CLI", "CLAUDE_CODE"])).toEqual(["CLAUDE_CODE", "GEMINI_CLI"]);
  });
});

describe("filterComparisonRows", () => {
  test("no filter keeps every row", () => {
    expect(sources({})).toHaveLength(PROVIDER_COMPARISON_ROWS.length);
  });

  test("a kind keeps its rows only", () => {
    expect(sources({ kinds: ["HOOK"] })).toEqual([".agents/hooks/"]);
  });

  test("a delivery keeps the rows a shown provider gets that way", () => {
    expect(sources({ delivery: ["GENERATED"] })).toEqual([
      ".agents/rules/guardrails/<name>.md deny",
      ".agents/hooks/",
      ".claude/settings.json Bash permissions",
    ]);
  });

  test("only differences compares the shown providers only", () => {
    const both = sources({ diff: true });
    expect(both).not.toContain(".agents/AGENTS.md");
    expect(both).not.toContain(".agents/roles/ .agents/workflows/ .agents/templates/");
    expect(both).toContain(".agents/rules/");
    expect(sources({ diff: true, providers: ["CURSOR", "GEMINI_CLI"] })).not.toContain(
      ".agents/rules/"
    );
  });

  test("only differences with one provider shown keeps every row", () => {
    expect(sources({ diff: true, providers: ["CODEX"] })).toHaveLength(
      PROVIDER_COMPARISON_ROWS.length
    );
  });

  test("the search matches the source or a shown path, ignoring case", () => {
    expect(sources({ search: "HOOKS.JSON" })).toEqual([".agents/hooks/"]);
    expect(sources({ search: "openai" })).toEqual([".agents/skills/<name>/agents/openai.yaml"]);
  });

  test("filters combine", () => {
    expect(sources({ kinds: ["SETTINGS"], delivery: ["NOT_READ"] })).toEqual([
      ".claude/settings.json Read and Edit denies",
      ".claude/settings.json other keys",
    ]);
  });
});
