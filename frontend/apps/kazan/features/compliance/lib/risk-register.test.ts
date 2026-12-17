import { describe, expect, test } from "bun:test";
import { createTranslator } from "next-intl";
import en from "@/locales/en.json";
import nl from "@/locales/nl.json";
import tr from "@/locales/tr.json";
import { assetCriticality, riskLevelFromScore, riskRatingText } from "./risk-register";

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

describe("riskRatingText", () => {
  const translate = createTranslator({ locale: "en", messages: en, namespace: "compliance.risks" });
  const t = (key: string) => translate(key as never);

  test("names a likelihood and gives its fixed definition", () => {
    expect(riskRatingText(t, "likelihood", 4)).toEqual({
      label: "4 Likely",
      definition: "Once or twice a year.",
    });
    expect(riskRatingText(t, "likelihood", 1)?.label).toBe("1 Rare");
    expect(riskRatingText(t, "likelihood", 5)?.label).toBe("5 Almost certain");
  });

  test("names an impact and gives its fixed definition", () => {
    expect(riskRatingText(t, "impact", 3)).toEqual({
      label: "3 Moderate",
      definition: en.compliance.risks.scales.impact["3"].definition,
    });
    expect(riskRatingText(t, "impact", 5)?.label).toBe("5 Severe");
  });

  test.each([0, 6, 2.5, Number.NaN])("has no text for %p, off the scale", (rating) => {
    expect(riskRatingText(t, "likelihood", rating)).toBeNull();
    expect(riskRatingText(t, "impact", rating)).toBeNull();
  });

  test.each([
    ["nl", nl],
    ["tr", tr],
  ] as const)("every rating has a name and a definition in %s", (_locale, messages) => {
    const scales = messages.compliance.risks.scales;
    for (const scale of ["likelihood", "impact"] as const) {
      for (const rating of ["1", "2", "3", "4", "5"] as const) {
        expect(scales[scale][rating].name.length).toBeGreaterThan(0);
        expect(scales[scale][rating].definition.length).toBeGreaterThan(0);
        expect(scales[scale][rating].definition).not.toBe(
          en.compliance.risks.scales[scale][rating].definition
        );
      }
    }
  });
});
