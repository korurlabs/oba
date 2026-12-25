import { describe, expect, test } from "bun:test";
import { renderToStaticMarkup } from "react-dom/server";
import { Checkbox } from "./checkbox";

describe("Checkbox", () => {
  test.each([
    ["checked", true],
    ["indeterminate", "indeterminate"],
  ] as const)("draws the %s mark in the colour made for the primary fill", (state, checked) => {
    const html = renderToStaticMarkup(<Checkbox checked={checked} />);

    expect(html).toContain(`data-[state=${state}]:bg-primary`);
    expect(html).toContain(`data-[state=${state}]:text-primary-foreground`);
    expect(html).toContain(`data-state="${state}"`);
  });
});
