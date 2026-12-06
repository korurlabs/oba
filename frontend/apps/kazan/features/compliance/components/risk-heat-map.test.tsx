import { describe, expect, test } from "bun:test";
import { renderToStaticMarkup } from "react-dom/server";
import { NextIntlClientProvider } from "next-intl";
import en from "@/locales/en.json";
import { RiskHeatMap } from "./risk-heat-map";

function markup(
  risks: { likelihood: number; impact: number }[],
  cell: { likelihood: number | null; impact: number | null } = { likelihood: null, impact: null }
): string {
  return renderToStaticMarkup(
    <NextIntlClientProvider locale="en" messages={en} timeZone="UTC">
      <RiskHeatMap
        risks={risks}
        likelihood={cell.likelihood}
        impact={cell.impact}
        onCellChange={() => undefined}
      />
    </NextIntlClientProvider>
  );
}

describe("RiskHeatMap", () => {
  test("draws 25 cells with the count of each", () => {
    const html = markup([
      { likelihood: 3, impact: 5 },
      { likelihood: 3, impact: 5 },
      { likelihood: 4, impact: 4 },
    ]);
    expect(html.match(/<button/g)).toHaveLength(25);
    expect(html).toContain('role="group"');
    expect(html).toContain("Likelihood 3, impact 5: 2 risks, High");
    expect(html).toContain("Likelihood 4, impact 4: 1 risk, Critical");
    expect(html).toContain("Likelihood 1, impact 1: no risks, Low");
  });

  test("marks the chosen cell", () => {
    const html = markup([{ likelihood: 2, impact: 4 }], { likelihood: 2, impact: 4 });
    expect(html.match(/aria-pressed="true"/g)).toHaveLength(1);
    expect(html.match(/aria-pressed="false"/g)).toHaveLength(24);
    expect(html).toMatch(/aria-pressed="true"[^>]*aria-label="Likelihood 2, impact 4/);
  });
});
