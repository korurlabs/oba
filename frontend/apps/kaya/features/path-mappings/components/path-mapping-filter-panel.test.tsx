import { describe, expect, test } from "bun:test";
import { renderToStaticMarkup } from "react-dom/server";
import { FilterPopoverPanel, type MultiFilterCategory } from "@oba/ui/sky/filter-popover";

import type { PathMappingFilterParams } from "../hooks/use-path-mapping-filter-params";
import {
  NO_PANEL_FILTERS,
  NO_PATH_MAPPING_FILTERS,
  OnlyDifferencesToggle,
  PathMappingFilterPanel,
  pathMappingFilterCategories,
} from "./path-mapping-filter-panel";

const NO_FILTERS: PathMappingFilterParams = {
  tools: [],
  kinds: [],
  delivery: [],
  diff: false,
  search: "",
};

const DISABLED = / disabled=""/;
const noop = () => undefined;

function categories(
  filters: PathMappingFilterParams = NO_FILTERS,
  onChange: (change: Partial<PathMappingFilterParams>) => void = noop
): MultiFilterCategory[] {
  return pathMappingFilterCategories(filters, onChange).map((category) => {
    if (category.mode !== "multi") throw new Error("expected a multi select");
    return category;
  });
}

/** The three categories in the panel's order, which the first test fixes. */
function threeCategories(
  filters: PathMappingFilterParams = NO_FILTERS,
  onChange: (change: Partial<PathMappingFilterParams>) => void = noop
): [MultiFilterCategory, MultiFilterCategory, MultiFilterCategory] {
  const [tools, kinds, delivery] = categories(filters, onChange);
  if (!tools || !kinds || !delivery) throw new Error("expected three categories");
  return [tools, kinds, delivery];
}

function toggle(
  filters: PathMappingFilterParams,
  tools: Parameters<typeof OnlyDifferencesToggle>[0]["tools"]
): string {
  return renderToStaticMarkup(
    <OnlyDifferencesToggle filters={filters} onChange={noop} tools={tools} />
  );
}

describe("pathMappingFilterCategories", () => {
  test("offers Tool, Kind of source and How delivered, all multi selects", () => {
    expect(categories().map((category) => [category.key, category.label])).toEqual([
      ["tools", "Tool"],
      ["kinds", "Kind of source"],
      ["delivery", "How delivered"],
    ]);
  });

  test("Tool lists the four tools, How delivered the four fixed words with their help", () => {
    const [tools, , delivery] = threeCategories();
    expect(tools.options.map((option) => option.label)).toEqual([
      "Claude Code",
      "Codex",
      "Cursor",
      "Gemini CLI",
    ]);
    expect(delivery.options.map((option) => option.label)).toEqual([
      "shortcut",
      "generated",
      "reads it itself",
      "not read",
    ]);
    expect(delivery.options[0]?.hint).toBe("a link to the file in .agents/");
  });

  test("Kind of source names every kind of source", () => {
    const kinds = threeCategories()[1];
    expect(kinds.options).toHaveLength(9);
    expect(kinds.options.map((option) => option.value)).toContain("REFERENCED");
  });

  test("each category shows the value of the URL filters", () => {
    const [tools, kinds, delivery] = threeCategories({
      ...NO_FILTERS,
      tools: ["CURSOR"],
      kinds: ["RULE"],
      delivery: ["GENERATED"],
    });
    expect(tools.value).toEqual(["CURSOR"]);
    expect(kinds.value).toEqual(["RULE"]);
    expect(delivery.value).toEqual(["GENERATED"]);
  });

  test("a change hands only its own field on and drops values the enum does not know", () => {
    const changes: Partial<PathMappingFilterParams>[] = [];
    const [tools, kinds, delivery] = threeCategories(NO_FILTERS, (change) => changes.push(change));
    tools.onChange(["GEMINI_CLI", "bogus", "CLAUDE_CODE"]);
    kinds.onChange(["HOOK", "nope"]);
    delivery.onChange(["NOT_READ", "x"]);
    expect(changes).toEqual([
      { tools: ["CLAUDE_CODE", "GEMINI_CLI"] },
      { kinds: ["HOOK"] },
      { delivery: ["NOT_READ"] },
    ]);
  });
});

describe("clearing", () => {
  test("Clear all empties the three categories and keeps the search and the toggle", () => {
    expect(NO_PANEL_FILTERS).toEqual({ tools: [], kinds: [], delivery: [] });
    expect("diff" in NO_PANEL_FILTERS).toBe(false);
    expect("search" in NO_PANEL_FILTERS).toBe(false);
  });

  test("the empty state clears everything, the toggle and the search too", () => {
    expect(NO_PATH_MAPPING_FILTERS).toEqual({
      tools: [],
      kinds: [],
      delivery: [],
      diff: false,
      search: "",
    });
  });
});

describe("PathMappingFilterPanel", () => {
  test("renders the shared filter button", () => {
    const html = renderToStaticMarkup(
      <PathMappingFilterPanel filters={NO_FILTERS} onChange={noop} />
    );
    expect(html).toContain("Filter");
    expect(html).toContain('aria-haspopup="dialog"');
  });

  test("the panel lists the three categories", () => {
    const html = renderToStaticMarkup(
      <FilterPopoverPanel
        categories={categories()}
        selectedKey={null}
        onSelectCategory={noop}
        search=""
        onSearchChange={noop}
        onClear={noop}
        labels={{
          trigger: "Filter",
          chooseCategory: "Select a field",
          searchOptions: "Search options",
          noOptions: "No options",
          loading: "Loading",
          clear: "Clear all",
        }}
      />
    );
    for (const label of ["Tool", "Kind of source", "How delivered"]) {
      expect(html).toContain(label);
    }
  });
});

describe("OnlyDifferencesToggle", () => {
  test("reads 'Only differences' and is enabled with two shown tools", () => {
    const html = toggle(NO_FILTERS, ["CLAUDE_CODE", "CODEX"]);
    expect(html).toContain("Only differences");
    expect(html).not.toMatch(DISABLED);
    expect(html).toContain('aria-pressed="false"');
  });

  test("is pressed when the URL asks for differences only", () => {
    const html = toggle({ ...NO_FILTERS, diff: true }, ["CLAUDE_CODE", "CODEX"]);
    expect(html).toContain('aria-pressed="true"');
  });

  test("is disabled while fewer than two tools are shown", () => {
    expect(toggle(NO_FILTERS, ["CODEX"])).toMatch(DISABLED);
    expect(toggle(NO_FILTERS, [])).toMatch(DISABLED);
  });

  test("is enabled again with a third tool", () => {
    expect(toggle(NO_FILTERS, ["CLAUDE_CODE", "CODEX", "CURSOR"])).not.toMatch(DISABLED);
  });
});
