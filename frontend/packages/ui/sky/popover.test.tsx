import { afterAll, describe, expect, mock, test } from "bun:test";
import { Fragment } from "react";
import { renderToStaticMarkup } from "react-dom/server";

// A static render draws no Radix portal, so the portal renders its content in
// place here. Everything else, the anchor and the popper that positions the
// content, is the real Radix popover.
const actualRadix = { ...(await import("radix-ui")) };
mock.module("radix-ui", () => ({
  ...actualRadix,
  Popover: { ...actualRadix.Popover, Portal: Fragment },
}));
afterAll(() => {
  mock.module("radix-ui", () => actualRadix);
});

const { Popover, PopoverAnchor, PopoverContent, PopoverTrigger } = await import("./popover");

function markup(open: boolean): string {
  return renderToStaticMarkup(
    <Popover open={open}>
      <PopoverAnchor asChild>
        <div id="search-field">
          <PopoverTrigger asChild>
            <input aria-label="Search" />
          </PopoverTrigger>
        </div>
      </PopoverAnchor>
      <PopoverContent>Results</PopoverContent>
    </Popover>
  );
}

describe("PopoverAnchor", () => {
  test("renders its child as the anchor, around the trigger", () => {
    const html = markup(false);
    expect(html).toContain('<div id="search-field" data-slot="popover-anchor">');
    expect(html).toContain('aria-expanded="false"');
    expect(html).not.toContain("Results");
  });

  test("opens the content in the same popover as the anchor", () => {
    const html = markup(true);
    expect(html).toContain('<div id="search-field" data-slot="popover-anchor">');
    expect(html).toContain('aria-expanded="true"');
    const controls = html.match(/aria-controls="([^"]+)"/)?.[1];
    expect(controls).toBeDefined();
    expect(html).toContain(`id="${controls}" data-slot="popover-content"`);
    expect(html).toContain('data-align="start"');
    expect(html).toContain("Results");
  });
});
