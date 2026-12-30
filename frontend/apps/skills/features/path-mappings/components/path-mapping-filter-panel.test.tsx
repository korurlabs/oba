import { describe, expect, test } from "bun:test";
import { createTranslator, NextIntlClientProvider, type Messages } from "next-intl";
import type { ReactElement } from "react";
import { renderToStaticMarkup } from "react-dom/server";
import { FilterPopoverPanel, type MultiFilterCategory } from "@oba/ui/sky/filter-popover";

import sharedMessages from "@oba/shared/locales/en";
import appMessages from "@/locales/en.json";

import type { PathMappingFilterParams } from "../hooks/use-path-mapping-filter-params";
import {
  NO_PANEL_FILTERS,
  NO_PATH_MAPPING_FILTERS,
  OnlyDifferencesToggle,
  PathMappingFilterPanel,
  pathMappingFilterCategories,
} from "./path-mapping-filter-panel";

const NO_FILTERS: PathMappingFilterParams = {
  providers: [],
  kinds: [],
  delivery: [],
  diff: false,
  search: "",
};

const DISABLED = / disabled=""/;
const noop = () => undefined;

const messages: Messages = { ...sharedMessages, ...appMessages };

/** A static render inside the app's real English messages, as its provider gives them. */
function markup(node: ReactElement): string {
  return renderToStaticMarkup(
    <NextIntlClientProvider locale="en" messages={messages} timeZone="UTC">
      {node}
    </NextIntlClientProvider>
  );
}

// The categories are built outside a component, so they take the translator of the same messages.
const t = createTranslator({ locale: "en", messages, namespace: "pathMappings" });

function categories(
  filters: PathMappingFilterParams = NO_FILTERS,
  onChange: (change: Partial<PathMappingFilterParams>) => void = noop
): MultiFilterCategory[] {
  return pathMappingFilterCategories(t, filters, onChange).map((category) => {
    if (category.mode !== "multi") throw new Error("expected a multi select");
    return category;
  });
}

/** The three categories in the panel's order, which the first test fixes. */
function threeCategories(
  filters: PathMappingFilterParams = NO_FILTERS,
  onChange: (change: Partial<PathMappingFilterParams>) => void = noop
): [MultiFilterCategory, MultiFilterCategory, MultiFilterCategory] {
  const [providers, kinds, delivery] = categories(filters, onChange);
  if (!providers || !kinds || !delivery) throw new Error("expected three categories");
  return [providers, kinds, delivery];
}

function toggle(
  filters: PathMappingFilterParams,
  providers: Parameters<typeof OnlyDifferencesToggle>[0]["providers"]
): string {
  return markup(<OnlyDifferencesToggle filters={filters} onChange={noop} providers={providers} />);
}

describe("pathMappingFilterCategories", () => {
  test("offers Provider, Kind of source and How delivered, all multi selects", () => {
    expect(categories().map((category) => [category.key, category.label])).toEqual([
      ["providers", "Provider"],
      ["kinds", "Kind of source"],
      ["delivery", "How delivered"],
    ]);
  });

  test("Provider lists the four providers, How delivered the four fixed words with their help", () => {
    const [providers, , delivery] = threeCategories();
    expect(providers.options.map((option) => option.label)).toEqual([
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
    const [providers, kinds, delivery] = threeCategories({
      ...NO_FILTERS,
      providers: ["CURSOR"],
      kinds: ["RULE"],
      delivery: ["GENERATED"],
    });
    expect(providers.value).toEqual(["CURSOR"]);
    expect(kinds.value).toEqual(["RULE"]);
    expect(delivery.value).toEqual(["GENERATED"]);
  });

  test("a change hands only its own field on and drops values the enum does not know", () => {
    const changes: Partial<PathMappingFilterParams>[] = [];
    const [providers, kinds, delivery] = threeCategories(NO_FILTERS, (change) =>
      changes.push(change)
    );
    providers.onChange(["GEMINI_CLI", "bogus", "CLAUDE_CODE"]);
    kinds.onChange(["HOOK", "nope"]);
    delivery.onChange(["NOT_READ", "x"]);
    expect(changes).toEqual([
      { providers: ["CLAUDE_CODE", "GEMINI_CLI"] },
      { kinds: ["HOOK"] },
      { delivery: ["NOT_READ"] },
    ]);
  });
});

describe("clearing", () => {
  test("Clear all empties the three categories and keeps the search and the toggle", () => {
    expect(NO_PANEL_FILTERS).toEqual({ providers: [], kinds: [], delivery: [] });
    expect("diff" in NO_PANEL_FILTERS).toBe(false);
    expect("search" in NO_PANEL_FILTERS).toBe(false);
  });

  test("the empty state clears everything, the toggle and the search too", () => {
    expect(NO_PATH_MAPPING_FILTERS).toEqual({
      providers: [],
      kinds: [],
      delivery: [],
      diff: false,
      search: "",
    });
  });
});

describe("PathMappingFilterPanel", () => {
  /** The page keeps the filter button every Skills list shares, with its shared label. */
  test("renders the shared filter button", () => {
    const html = markup(<PathMappingFilterPanel filters={NO_FILTERS} onChange={noop} />);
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
    for (const label of ["Provider", "Kind of source", "How delivered"]) {
      expect(html).toContain(label);
    }
  });
});

describe("OnlyDifferencesToggle", () => {
  test("reads 'Only differences' and is enabled with two shown providers", () => {
    const html = toggle(NO_FILTERS, ["CLAUDE_CODE", "CODEX"]);
    expect(html).toContain("Only differences");
    expect(html).not.toMatch(DISABLED);
    expect(html).toContain('aria-pressed="false"');
  });

  test("is pressed when the URL asks for differences only", () => {
    const html = toggle({ ...NO_FILTERS, diff: true }, ["CLAUDE_CODE", "CODEX"]);
    expect(html).toContain('aria-pressed="true"');
  });

  test("is disabled while fewer than two providers are shown", () => {
    expect(toggle(NO_FILTERS, ["CODEX"])).toMatch(DISABLED);
    expect(toggle(NO_FILTERS, [])).toMatch(DISABLED);
  });

  test("is enabled again with a third provider", () => {
    expect(toggle(NO_FILTERS, ["CLAUDE_CODE", "CODEX", "CURSOR"])).not.toMatch(DISABLED);
  });
});
