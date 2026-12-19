import { describe, expect, test } from "bun:test";
import { renderToStaticMarkup } from "react-dom/server";

import { DialogFooter } from "./dialog";

describe("DialogFooter", () => {
  test("wraps its buttons once they sit in a row, so a narrow phone keeps the dialog's width", () => {
    const html = renderToStaticMarkup(
      <DialogFooter>
        <button type="button">Cancel</button>
        <button type="button">Confirm</button>
      </DialogFooter>
    );
    const footer = html.match(/<div data-slot="dialog-footer" class="([^"]+)"/)?.[1]?.split(" ");
    expect(footer).toContain("sm:flex-row");
    expect(footer).toContain("sm:flex-wrap");
  });

  test("keeps a caller's layout class", () => {
    const html = renderToStaticMarkup(<DialogFooter className="sm:justify-between" />);
    expect(html).toContain("sm:justify-between");
    expect(html).not.toContain("sm:justify-end");
  });
});
