import { describe, expect, test } from "bun:test";
import {
  assetCriticality,
  buildRiskHeatMap,
  filterRisksByCell,
  riskLevelFromScore,
} from "./risk-register";

describe("riskLevelFromScore", () => {
  test.each([
    [1, "LOW"],
    [5, "LOW"],
    [6, "MEDIUM"],
    [10, "MEDIUM"],
    [11, "HIGH"],
    [15, "HIGH"],
    [16, "CRITICAL"],
    [25, "CRITICAL"],
  ])("score %i is %s", (score, level) => {
    expect(riskLevelFromScore(score)).toBe(level as ReturnType<typeof riskLevelFromScore>);
  });
});

describe("assetCriticality", () => {
  test("is the median of the three levels", () => {
    // KAST-07 domain names: low, high, high → high.
    expect(assetCriticality("LOW", "HIGH", "HIGH")).toBe("HIGH");
    // KAST-15 monitoring: medium, high, medium → medium.
    expect(assetCriticality("MEDIUM", "HIGH", "MEDIUM")).toBe("MEDIUM");
    // KAST-23 Redis: only confidentiality is high → one step down.
    expect(assetCriticality("HIGH", "MEDIUM", "LOW")).toBe("MEDIUM");
    expect(assetCriticality("LOW", "LOW", "HIGH")).toBe("LOW");
  });
});

/** A register of 26 risks: 2×4: 2 · 3×4: 6 · 3×5: 10 · 4×3: 1 · 4×4: 6 · 5×5: 1. */
function kalkanRisks() {
  const cells: [number, number, number][] = [
    [2, 4, 2],
    [3, 4, 6],
    [3, 5, 10],
    [4, 3, 1],
    [4, 4, 6],
    [5, 5, 1],
  ];
  return cells.flatMap(([likelihood, impact, count]) =>
    Array.from({ length: count }, () => ({ likelihood, impact }))
  );
}

describe("buildRiskHeatMap", () => {
  test("is 5 × 5 with likelihood 5 on top and impact 1 on the left", () => {
    const rows = buildRiskHeatMap([]);
    expect(rows).toHaveLength(5);
    expect(rows.map((row) => row.likelihood)).toEqual([5, 4, 3, 2, 1]);
    for (const row of rows) {
      expect(row.cells.map((cell) => cell.impact)).toEqual([1, 2, 3, 4, 5]);
      for (const cell of row.cells) expect(cell.likelihood).toBe(row.likelihood);
      for (const cell of row.cells) expect(cell.count).toBe(0);
    }
  });

  test("counts the risks per cell", () => {
    const rows = buildRiskHeatMap(kalkanRisks());
    const count = (likelihood: number, impact: number) =>
      rows.find((row) => row.likelihood === likelihood)?.cells.find((c) => c.impact === impact)
        ?.count;
    expect(count(2, 4)).toBe(2);
    expect(count(3, 4)).toBe(6);
    expect(count(3, 5)).toBe(10);
    expect(count(4, 3)).toBe(1);
    expect(count(4, 4)).toBe(6);
    expect(count(5, 5)).toBe(1);
    expect(rows.flatMap((row) => row.cells).reduce((sum, cell) => sum + cell.count, 0)).toBe(26);
  });

  test("colours every cell by the level of its score", () => {
    const rows = buildRiskHeatMap([]);
    const cell = (likelihood: number, impact: number) =>
      rows.find((row) => row.likelihood === likelihood)?.cells.find((c) => c.impact === impact);
    expect(cell(1, 5)?.level).toBe("LOW");
    expect(cell(2, 3)?.level).toBe("MEDIUM");
    expect(cell(3, 5)?.level).toBe("HIGH");
    expect(cell(4, 4)?.level).toBe("CRITICAL");
    expect(cell(5, 5)?.level).toBe("CRITICAL");
  });

  test("leaves out ratings outside 1 to 5", () => {
    const rows = buildRiskHeatMap([
      { likelihood: 0, impact: 3 },
      { likelihood: 6, impact: 6 },
    ]);
    expect(rows.flatMap((row) => row.cells).every((cell) => cell.count === 0)).toBe(true);
  });
});

describe("filterRisksByCell", () => {
  const risks = kalkanRisks().map((risk, index) => ({ ...risk, id: String(index) }));

  test("keeps only the risks of the chosen cell", () => {
    const inCell = filterRisksByCell(risks, 3, 5);
    expect(inCell).toHaveLength(10);
    expect(inCell.every((risk) => risk.likelihood === 3 && risk.impact === 5)).toBe(true);
  });

  test("keeps every risk without a full cell", () => {
    expect(filterRisksByCell(risks, null, null)).toHaveLength(26);
    expect(filterRisksByCell(risks, 3, null)).toHaveLength(26);
  });
});
