import { Extension } from "@tiptap/core";

/** The part of markdown-it that decides what raw HTML in Markdown turns into. */
interface MarkdownIt {
  renderer: {
    rules: Record<string, (tokens: { content: string }[], index: number) => string>;
  };
}

const TAG = /<\/?([a-z][^\s/<>]*)(?:"[^"]*"|'[^']*'|[^"'<>])*>/gi;

/** Whether HTML has an element of this name. A name with a hyphen is only ever a custom element. */
function isHtmlElement(name: string): boolean {
  return !name.includes("-") && !(document.createElement(name) instanceof HTMLUnknownElement);
}

/**
 * Turns every tag that is not HTML into the text it was meant as. People write
 * placeholders such as `<KEY>` in their text; read as a tag, one is invisible
 * and the next save removes it for good.
 */
export function unknownTagsToText(html: string): string {
  return html.replace(TAG, (tag: string, name: string) =>
    isHtmlElement(name)
      ? tag
      : tag.replaceAll("&", "&amp;").replaceAll("<", "&lt;").replaceAll(">", "&gt;")
  );
}

const renderHtml = (tokens: { content: string }[], index: number): string =>
  unknownTagsToText(tokens[index]?.content ?? "");

/** Shows a tag that is not HTML as text, and so keeps it when the text is saved. */
export const UnknownTagsAsText = Extension.create({
  name: "unknownTagsAsText",
  addStorage() {
    return {
      markdown: {
        parse: {
          setup(markdownIt: MarkdownIt) {
            markdownIt.renderer.rules.html_inline = renderHtml;
            markdownIt.renderer.rules.html_block = renderHtml;
          },
        },
      },
    };
  },
});
