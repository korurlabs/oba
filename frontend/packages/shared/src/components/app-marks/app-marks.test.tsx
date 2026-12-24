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
    expect(html).toContain("text-[#1f7fd9] dark:text-[#4aa3ff]");
  });

  test("takes a class, so a caller can size and colour it", () => {
    const html = renderToStaticMarkup(<Mark className="size-6 text-white" />);

    expect(html).toContain("size-6 text-white");
    expect(html).not.toContain("text-[#1f7fd9]");
  });
});

test("every app has a drawing of its own", () => {
  const drawings = MARKS.map(([, Mark]) => renderToStaticMarkup(<Mark />));

  expect(new Set(drawings).size).toBe(MARKS.length);
});
