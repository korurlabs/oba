import { describe, expect, test } from "bun:test";
import { assetCriticality, riskLevelFromScore } from "./risk-register";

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
