import { describe, expect, test } from "bun:test";
import { readFileSync } from "node:fs";

const css = readFileSync(new URL("./styles.css", import.meta.url), "utf8");

/** The hex tokens of the first rule that opens with the selector. */
function tokensOf(selector: string): Record<string, string> {
  const start = css.indexOf(`\n${selector} {`);
  const rule = css.slice(start, css.indexOf("\n}", start));
  return Object.fromEntries(
    [...rule.matchAll(/--([a-z-]+): (#[0-9a-f]{6});/g)].map((match) => [match[1], match[2]])
  );
}

function luminance(hex: string): number {
  const [red, green, blue] = [1, 3, 5].map((start) => {
    const channel = parseInt(hex.slice(start, start + 2), 16) / 255;
    return channel <= 0.03928 ? channel / 12.92 : ((channel + 0.055) / 1.055) ** 2.4;
  });
  return 0.2126 * red + 0.7152 * green + 0.0722 * blue;
}

/** The WCAG contrast ratio of two colours. */
function contrast(first: string, second: string): number {
  const [light, dark] = [luminance(first), luminance(second)].sort((a, b) => b - a);
  return (light + 0.05) / (dark + 0.05);
}

describe.each([
  ["light", ":root"],
  ["dark", ":root.dark"],
])("the %s theme", (_name, selector) => {
  const tokens = tokensOf(selector);

  test("a filled button's text is readable", () => {
    expect(contrast(tokens["primary-foreground"], tokens.primary)).toBeGreaterThanOrEqual(4.5);
  });

  test("a link is readable on the page, a card and a tinted surface", () => {
    for (const surface of [tokens.background, tokens.card, tokens.muted, tokens.accent]) {
      expect(contrast(tokens.primary, surface)).toBeGreaterThanOrEqual(4.5);
    }
  });

  test("the app menu's texts are readable on the panel, a hovered app and the current app", () => {
    for (const surface of [tokens.popover, tokens["app-menu-hover"], tokens["app-menu-current"]]) {
      for (const text of ["foreground", "muted", "link"]) {
        expect(contrast(tokens[`app-menu-${text}`], surface)).toBeGreaterThanOrEqual(4.5);
      }
    }
  });

  test("the edge of a field stands out from the page and a card", () => {
    expect(contrast(tokens.input, tokens.background)).toBeGreaterThanOrEqual(3);
    expect(contrast(tokens.input, tokens.card)).toBeGreaterThanOrEqual(3);
  });
});

describe.each([
  ["light", '[data-slot="sidebar"][data-variant="sidebar"]'],
  ["dark", '.dark [data-slot="sidebar"][data-variant="sidebar"]'],
])("the attached menu in the %s theme", (_name, selector) => {
  const tokens = tokensOf(selector);

  test("a link's text is readable on the menu, while hovered and as the page in view", () => {
    for (const surface of [tokens.sidebar!, tokens["sidebar-accent"]!]) {
      expect(contrast(tokens["sidebar-foreground"]!, surface)).toBeGreaterThanOrEqual(4.5);
    }
    expect(
      contrast(tokens["sky-menu-active-foreground"]!, tokens["sky-menu-active"]!)
    ).toBeGreaterThanOrEqual(4.5);
  });

  test("a section's name and the collapse button are readable on the menu", () => {
    for (const text of ["sky-menu-label", "muted-foreground"]) {
      expect(contrast(tokens[text]!, tokens.sidebar!)).toBeGreaterThanOrEqual(4.5);
    }
  });
});
