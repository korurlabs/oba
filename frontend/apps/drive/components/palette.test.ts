import { describe, expect, test } from "bun:test";
import { readFileSync } from "node:fs";

const css = readFileSync(new URL("../app/globals.css", import.meta.url), "utf8");

/** The hex tokens of the rule that opens with the selector. */
function tokensOf(selector: string): Map<string, string> {
  const start = css.indexOf(`\n${selector} {`);
  const rule = css.slice(start, css.indexOf("\n}", start));
  return new Map(
    [...rule.matchAll(/--([a-z-]+): (#[0-9a-f]{6});/g)].map((match) => [
      String(match[1]),
      String(match[2]),
    ])
  );
}

function luminance(hex: string): number {
  const channelAt = (start: number) => {
    const channel = parseInt(hex.slice(start, start + 2), 16) / 255;
    return channel <= 0.03928 ? channel / 12.92 : ((channel + 0.055) / 1.055) ** 2.4;
  };
  return 0.2126 * channelAt(1) + 0.7152 * channelAt(3) + 0.0722 * channelAt(5);
}

/** The WCAG contrast ratio of two colours. */
function contrast(first: string, second: string): number {
  const [one, other] = [luminance(first), luminance(second)];
  return (Math.max(one, other) + 0.05) / (Math.min(one, other) + 0.05);
}

const light = tokensOf(":root");

describe.each([
  ["light", light],
  // A colour the dark palette does not name is the light one.
  ["dark", new Map([...light, ...tokensOf(":root.dark")])],
])("Drive's %s palette", (_name, tokens) => {
  /** The lowest contrast of any of the colours on any of the surfaces. */
  const lowest = (colours: string[], surfaces: string[]) =>
    Math.min(
      ...colours.flatMap((colour) =>
        surfaces.map((surface) => contrast(tokens.get(colour) ?? "", tokens.get(surface) ?? ""))
      )
    );

  test("the edge of a field stands out from a panel, a menu and the field itself", () => {
    expect(lowest(["input"], ["background", "card", "popover", "field"])).toBeGreaterThanOrEqual(3);
  });

  test("text, muted text and links are readable on every surface", () => {
    const texts = ["foreground", "body", "muted-foreground", "link"];
    const surfaces = ["card", "page", "panel", "band", "muted"];
    expect(lowest(texts, surfaces)).toBeGreaterThanOrEqual(4.5);
  });

  test("a filled button's text is readable", () => {
    expect(lowest(["primary-foreground"], ["primary"])).toBeGreaterThanOrEqual(4.5);
  });
});
