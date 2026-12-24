import { describe, expect, test } from "bun:test";
import { renderToStaticMarkup } from "react-dom/server";
import { APP_MARKS } from "../../constants/apps";

const MARKS = Object.entries(APP_MARKS);

describe.each(MARKS)("%s mark", (_id, Mark) => {
  test("is decorative and drawn in the shared 24-unit square", () => {
    const html = renderToStaticMarkup(<Mark />);

    expect(html).toContain('viewBox="0 0 24 24"');
    expect(html).toContain('aria-hidden="true"');
    expect(html).toContain('focusable="false"');
    expect(html).not.toContain("<text");
  });

  test("takes the text colour, with a faint fill on its main shape", () => {
    const html = renderToStaticMarkup(<Mark />);

    expect(html).toContain('stroke="currentColor"');
    expect(html).toContain('fill="currentColor" fill-opacity="0.14"');
    expect(html).toContain('class="text-app-mark"');
  });

  test("takes a class, so a caller can size and colour it", () => {
    const html = renderToStaticMarkup(<Mark className="size-6 text-white" />);

    // The whole attribute: a default colour left for either theme would show here.
    expect(html).toContain('class="size-6 text-white"');
  });
});

test("every app has a drawing of its own", () => {
  const drawings = MARKS.map(([, Mark]) => renderToStaticMarkup(<Mark />));

  expect(new Set(drawings).size).toBe(MARKS.length);
});
