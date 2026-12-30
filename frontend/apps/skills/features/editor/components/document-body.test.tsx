import { describe, expect, test } from "bun:test";
import { NextIntlClientProvider } from "next-intl";
import type { ReactElement } from "react";
import { renderToStaticMarkup } from "react-dom/server";

import sharedMessages from "@oba/shared/locales/en";
import appMessages from "@/locales/en.json";

import { DocumentBody } from "./document-body";
import { MarkdownPreview } from "./markdown-preview";
import { ViewToggle } from "./view-toggle";

const messages = { ...sharedMessages, ...appMessages };

/** A static render inside the app's real English messages, as its provider gives them. */
function markup(node: ReactElement): string {
  return renderToStaticMarkup(
    <NextIntlClientProvider locale="en" messages={messages} timeZone="UTC">
      {node}
    </NextIntlClientProvider>
  );
}

const NOTE =
  "---\nname: core\nalwaysApply: true\n---\n# Core\n\nSee <script>alert(1)</script> and <b>bold</b>.\n";

function body(path: string, view: "edit" | "preview" | "split"): string {
  return markup(
    <DocumentBody path={path} text={NOTE} view={view} onChange={() => undefined} label="Text" />
  );
}

describe("ViewToggle", () => {
  /** ViewToggle offers the three views by name and marks only the chosen one as pressed. */
  test("offers Edit, Preview and Split with the chosen one pressed", () => {
    const html = markup(<ViewToggle view="split" onChange={() => undefined} />);
    expect(html).toContain('aria-label="View"');
    for (const label of ["Edit", "Preview", "Split"]) {
      expect(html).toContain(`aria-label="${label}"`);
    }
    const pressed = html.match(/<button[^>]*aria-checked="true"[^>]*>/g) ?? [];
    expect(pressed).toHaveLength(1);
    expect(pressed[0]).toContain('aria-label="Split"');
  });
});

describe("DocumentBody", () => {
  test("edit shows the editor and no preview", () => {
    const html = body("AGENTS.md", "edit");
    expect(html).toContain('aria-busy="true"');
    expect(html).not.toContain('aria-label="Preview"');
  });

  test("preview shows the rendered file and no editor", () => {
    const html = body("AGENTS.md", "preview");
    expect(html).toContain('aria-label="Preview"');
    expect(html).not.toContain('aria-busy="true"');
  });

  test("split shows the editor beside the preview", () => {
    const html = body("AGENTS.md", "split");
    expect(html).toContain('aria-label="Preview"');
    expect(html).toContain('aria-busy="true"');
  });

  test("a file that is not Markdown always shows as text", () => {
    for (const view of ["preview", "split"] as const) {
      const html = body(".claude/settings.json", view);
      expect(html).not.toContain('aria-label="Preview"');
      expect(html).toContain('aria-busy="true"');
    }
  });
});

describe("MarkdownPreview", () => {
  /** MarkdownPreview shows the frontmatter as a labelled table of its fields. */
  test("shows the frontmatter as a table of its fields", () => {
    const html = markup(<MarkdownPreview text={NOTE} />);
    expect(html).toContain('aria-label="Frontmatter"');
    expect(html).toContain("alwaysApply");
    expect(html).toContain("true");
  });

  /** MarkdownPreview escapes HTML in the file, so a script in a rule never runs. */
  test("HTML in the file stays text", () => {
    const html = markup(<MarkdownPreview text={NOTE} />);
    expect(html).not.toContain("<script");
    expect(html).not.toContain("<b>");
    expect(html).toContain("&lt;script&gt;alert(1)&lt;/script&gt;");
  });

  /** MarkdownPreview says so when a file has frontmatter but no body. */
  test("a file with no body says so", () => {
    const html = markup(<MarkdownPreview text={"---\nname: x\n---\n"} />);
    expect(html).toContain("The file has no body.");
  });
});
