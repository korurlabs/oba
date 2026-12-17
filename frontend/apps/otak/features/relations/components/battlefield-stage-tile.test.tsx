import { describe, expect, test } from "bun:test";
import type { ReactElement } from "react";
import { renderToStaticMarkup } from "react-dom/server";
import { NextIntlClientProvider } from "next-intl";
import en from "@/locales/en.json";
import { BattlefieldStageTile } from "./battlefield-stage-tile";
import type { StageSummary } from "../lib/battlefield-overview";

// The tile with the real English texts, read from the markup.

function summary(stage: StageSummary["stage"], count: number, value: number | null): StageSummary {
  return { stage, count, value, quiet: 0, unowned: 0 };
}

/** The accessible name of the tile's button. */
function accessibleName(tile: ReactElement): string | null {
  const html = renderToStaticMarkup(
    <NextIntlClientProvider locale="en" messages={en} timeZone="UTC">
      {tile}
    </NextIntlClientProvider>
  );
  return /aria-label="([^"]*)"/.exec(html)?.[1] ?? null;
}

describe("BattlefieldStageTile", () => {
  test("the won tile names its win rate for a screen reader", () => {
    const name = accessibleName(
      <BattlefieldStageTile
        summary={summary("CLOSED", 5, 1200)}
        winRate={0.625}
        onOpen={() => {}}
      />
    );

    expect(name).toContain("Closed (won)");
    expect(name).toContain("63% won, all time");
  });

  test("a tile without a win rate is named by its stage, count and value only", () => {
    const name = accessibleName(
      <BattlefieldStageTile summary={summary("LOST", 2, null)} winRate={null} onOpen={() => {}} />
    );

    expect(name).toBe("Lost, 2 relations, No value");
  });
});
