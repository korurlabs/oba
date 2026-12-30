import { describe, expect, test } from "bun:test";
import { NextIntlClientProvider } from "next-intl";
import type { ReactElement } from "react";
import { renderToStaticMarkup } from "react-dom/server";

import sharedMessages from "@oba/shared/locales/en";
import appMessages from "@/locales/en.json";

import { ReadPreview } from "./file-content";

const messages = { ...sharedMessages, ...appMessages };

/** A static render inside the app's real English messages, as its provider gives them. */
function markup(node: ReactElement): string {
  return renderToStaticMarkup(
    <NextIntlClientProvider locale="en" messages={messages} timeZone="UTC">
      {node}
    </NextIntlClientProvider>
  );
}

const NOTE = "---\nname: forms\ndescription: How forms validate\npaths: src/**\n---\n# Forms\n";

describe("ReadPreview", () => {
  /** ReadPreview folds the frontmatter into one line with its field count and shows the body. */
  test("closes the frontmatter to one line and renders the body under it", () => {
    const html = markup(<ReadPreview text={NOTE} />);
    expect(html).toContain('aria-expanded="false"');
    expect(html).toContain("Frontmatter, 3 fields");
    expect(html).not.toContain('aria-label="Frontmatter"');
    expect(html).not.toContain("How forms validate");
    expect(html).toContain(">Forms</p>");
  });

  /** ReadPreview shows no frontmatter line for a file without frontmatter. */
  test("a file without frontmatter shows only its body", () => {
    const html = markup(<ReadPreview text={"# Title\n"} />);
    expect(html).not.toContain("Frontmatter");
  });
});
