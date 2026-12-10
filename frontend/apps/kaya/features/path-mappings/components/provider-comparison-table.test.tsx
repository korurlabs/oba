import { describe, expect, test } from "bun:test";
import { NextIntlClientProvider } from "next-intl";
import type { ReactElement } from "react";
import { renderToStaticMarkup } from "react-dom/server";

import sharedMessages from "@oba/shared/locales/en";
import appMessages from "@/locales/en.json";

import { PROVIDER_COMPARISON_ROWS, withCounts } from "../schemas/provider-comparison.fixture";
import type { AgentProvider, ProviderComparisonResponse } from "../schemas";
import { DeliveryLegend, ProviderComparisonTable } from "./provider-comparison-table";

function rowAt(index: number): ProviderComparisonResponse {
  const row = PROVIDER_COMPARISON_ROWS[index];
  if (!row) throw new Error(`fixture has no row ${index}`);
  return row;
}

const TWO: AgentProvider[] = ["CLAUDE_CODE", "CODEX"];

const messages = { ...sharedMessages, ...appMessages };

/** A static render inside the app's real English messages, as its provider gives them. */
function markup(node: ReactElement): string {
  return renderToStaticMarkup(
    <NextIntlClientProvider locale="en" messages={messages} timeZone="UTC">
      {node}
    </NextIntlClientProvider>
  );
}

function table(providers: AgentProvider[] = TWO, rows = PROVIDER_COMPARISON_ROWS): string {
  return markup(<ProviderComparisonTable rows={rows} providers={providers} />);
}

/** Removes tags until none is left, so that a tag split by another cannot survive one pass. */
function textOf(markup: string): string {
  let text = markup;
  let previous = "";
  while (text !== previous) {
    previous = text;
    text = text.replace(/<[^>]*>/g, "");
  }
  return text;
}

function headings(html: string): string[] {
  return [...html.matchAll(/<th[^>]*>(.*?)<\/th>/g)].map((match: RegExpMatchArray) =>
    textOf(match[1] ?? "")
  );
}

describe("ProviderComparisonTable", () => {
  test("reads left to right: the source, then one column per provider", () => {
    expect(headings(table())).toEqual(["In .agents/ (source)", "Claude Code", "Codex"]);
  });

  test("a provider column is headed by an arrow", () => {
    const html = table();
    const head = html.slice(html.indexOf("Claude Code") - 200, html.indexOf("Claude Code"));
    expect(head).toContain("lucide-arrow-right");
  });

  test("an added Cursor column follows the others, in the server's order", () => {
    expect(headings(table(["CLAUDE_CODE", "CODEX", "CURSOR"]))).toEqual([
      "In .agents/ (source)",
      "Claude Code",
      "Codex",
      "Cursor",
    ]);
    expect(table(TWO)).not.toContain("Cursor");
  });

  test("a shortcut shows its path, the word and no reason", () => {
    const html = table(TWO, [rowAt(0)]);
    expect(html).toContain(">AGENTS.md<");
    expect(html).toContain(">shortcut<");
  });

  test("shows the delivery words generated and reads it itself", () => {
    const html = table();
    expect(html).toContain(">generated<");
    expect(html).toContain(">reads it itself<");
    expect(html).toContain(".codex/hooks.json");
  });

  test("a source a provider does not read shows 'not read' with its reason", () => {
    const html = table(TWO, [rowAt(1)]);
    expect(html).toContain(
      "not read (Codex has no rules folder; it reads a rule only when AGENTS.md names its path)"
    );
  });

  test("a note shows under the path of a shown delivery", () => {
    expect(table(TWO, [rowAt(2)])).toContain("permissions.allow, ask or deny");
  });

  test("the source count shows beside the source, with a text for screen readers", () => {
    const html = table(TWO, withCounts([1, 3]));
    expect(html).toContain("(1)");
    expect(html).toContain("1 file<");
    expect(html).toContain("(3)");
    expect(html).toContain("3 files");
  });

  test("an unknown count shows nothing and a zero count shows (0)", () => {
    expect(table()).not.toMatch(/\(\d+\)/);
    expect(table(TWO, withCounts([0]))).toContain("(0)");
  });

  test("a provider the server left out of a row shows a dash", () => {
    const first = rowAt(0);
    const row: ProviderComparisonResponse = { ...first, providers: first.providers.slice(0, 1) };
    expect(table(TWO, [row])).toContain(">-<");
  });
});

describe("DeliveryLegend", () => {
  /** The legend reads the four delivery words and their help from the locale file, each once. */
  test("explains the four fixed words once", () => {
    const html = markup(<DeliveryLegend />);
    for (const word of ["shortcut", "generated", "reads it itself", "not read"]) {
      expect(html).toContain(`>${word}</dt>`);
    }
    expect(html).toContain("a link to the file in .agents/");
  });
});
