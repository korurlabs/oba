import { afterAll, beforeAll, describe, expect, test } from "bun:test";
import { GlobalRegistrator } from "@happy-dom/global-registrator";
import { Editor, type AnyExtension } from "@tiptap/core";
import { NextIntlClientProvider } from "next-intl";
import { act } from "react";
import { createRoot } from "react-dom/client";

import en from "../locales/en.json";
import { Locale } from "../types";
import { MarkdownEditor } from "./markdown-editor";

const actGlobal = globalThis as { IS_REACT_ACT_ENVIRONMENT?: boolean };
const previousActEnvironment = actGlobal.IS_REACT_ACT_ENVIRONMENT;

let extensions: AnyExtension[];

beforeAll(async () => {
  GlobalRegistrator.register();
  actGlobal.IS_REACT_ACT_ENVIRONMENT = true;
  extensions = await renderedExtensions();
});

afterAll(async () => {
  actGlobal.IS_REACT_ACT_ENVIRONMENT = previousActEnvironment;
  await GlobalRegistrator.unregister();
});

/**
 * The extensions of the mounted component itself, so the tests cannot pass on
 * a copy of the list that has drifted from the one users save with.
 */
async function renderedExtensions(): Promise<AnyExtension[]> {
  const container = document.body.appendChild(document.createElement("div"));
  const root = createRoot(container);
  try {
    await act(async () => {
      root.render(
        <NextIntlClientProvider locale={Locale.EN} messages={en} timeZone="UTC">
          <MarkdownEditor readOnly value="" onChange={() => undefined} />
        </NextIntlClientProvider>
      );
    });
    const mounted = container.querySelector<HTMLElement & { editor?: Editor }>(".ProseMirror");
    if (!mounted?.editor) throw new Error("The Markdown editor did not mount");
    return mounted.editor.options.extensions;
  } finally {
    await act(async () => root.unmount());
    container.remove();
  }
}

/** What the editor saves for a stored text that is opened and not changed. */
function roundTrip(content: string): string {
  const editor = new Editor({ extensions, content });
  try {
    const { markdown } = editor.storage as unknown as {
      markdown: { getMarkdown(): string };
    };
    return markdown.getMarkdown();
  } finally {
    editor.destroy();
  }
}

describe("without mentions, the saved Markdown stays as it is", () => {
  test.each([
    ["code with three backticks", "~~~js\na\n```\nb\n~~~", "```js\na\n```\nb\n```"],
    ["a code language with a backtick", "~~~a`b\nx\n~~~", "```a`b\nx\n```"],
    [
      "an HTML table without a header row",
      "<table><tbody><tr><td>a`b</td></tr></tbody></table>",
      '<table style="min-width: 25px;">\n<colgroup><col style="min-width: 25px;"></colgroup><tbody><tr><td><p>a`b</p></td></tr></tbody>\n</table>',
    ],
    [
      "an image attribute with a backtick",
      '<img src="https://x.test/a.png" alt="a`b">',
      '<img src="https://x.test/a.png" alt="a`b" loading="lazy" decoding="async">',
    ],
    [
      "an image in a tight list item, before a nested list",
      '- a <img src="https://x.test/a.png" alt="i">\n  - b',
      '- a\n\n  <img src="https://x.test/a.png" alt="i" loading="lazy" decoding="async">\n  - b',
    ],
    [
      "a link with a backtick in its address and title",
      '<a href="https://x.test/a`b" title="t`u">x</a>',
      '[x](https://x.test/a`b "t`u")',
    ],
  ])("%s", (_name, stored, saved) => {
    expect(roundTrip(stored)).toBe(saved);
  });
});
