import { getHTMLFromFragment } from "@tiptap/core";
import { Table } from "@tiptap/extension-table";
import { Fragment, type Node as ProseMirrorNode } from "@tiptap/pm/model";
import { defaultMarkdownSerializer } from "prosemirror-markdown";

import { entityMentionTarget, entityMentionToken } from "./markdown-editor-mention";

// The backend finds mentions in the stored Markdown with patterns: it reads a
// token anywhere outside backticks, also where no reader sees it, and it reads
// everything after three backticks as code. These serializers therefore keep
// tokens and backticks out of the hidden parts of what the editor saves.

/** The parts of tiptap-markdown's serializer state that these serializers use. */
export interface CodeBlockMarkdownSerializerState {
  write(content: string): void;
  text(text: string, escape: boolean): void;
  ensureNewLine(): void;
  closeBlock(node: ProseMirrorNode): void;
}

export interface HtmlBlockSerializerState {
  inTightList: boolean;
  closeBlock(node: ProseMirrorNode): void;
  flushClose(size: number): void;
}

export interface TableMarkdownSerializerState
  extends HtmlBlockSerializerState, Omit<CodeBlockMarkdownSerializerState, "text"> {
  inTable: boolean;
  renderInline(node: ProseMirrorNode): void;
}

function toEntities(text: string, characters: RegExp): string {
  return text.replace(characters, (character) => `&#${character.charCodeAt(0)};`);
}

/**
 * The default link serializer, with `<` and `>` encoded in the address and the
 * title, so that neither can hold a mention token.
 */
export function linkMarkdownSerializer({ encodeBackticks }: { encodeBackticks: boolean }) {
  const link = defaultMarkdownSerializer.marks.link!;
  const defaultClose = link.close as Exclude<typeof link.close, string>;

  const close: typeof defaultClose = (state, mark, parent, index) => {
    let href = (mark.attrs.href as string).replace(/</g, "%3C").replace(/>/g, "%3E");
    let title = (mark.attrs.title as string | null)?.replace(/</g, "&lt;").replace(/>/g, "&gt;");
    if (encodeBackticks) {
      href = href.replace(/`/g, "%60");
      title = title?.replace(/`/g, "&#96;");
    }
    return defaultClose(state, mark.type.create({ ...mark.attrs, href, title }), parent, index);
  };
  return { ...link, close };
}

/**
 * Writes a code block as a fence, or as one line of HTML when the code holds
 * three backticks. A longer fence would not do: for the backend, any three
 * backticks end the code, and a token after them would become a mention.
 */
export function serializeCodeBlockMarkdown(
  state: CodeBlockMarkdownSerializerState,
  node: ProseMirrorNode
): void {
  const code = node.textContent;
  let language = (node.attrs.language as string | null) || "";
  // No real language name holds these, and the fence would write them as they are.
  if (/[`<>]/.test(language)) language = "";
  if (code.includes("```")) {
    const special = /[&<>"`\r\n]/g;
    const attribute = language && ` class="language-${toEntities(language, special)}"`;
    state.write(`<pre><code${attribute}>${toEntities(code, special)}</code></pre>`);
  } else {
    state.write("```" + language + "\n");
    state.text(code, false);
    state.ensureNewLine();
    state.write("```");
  }
  state.closeBlock(node);
}

/**
 * Makes the HTML of a DOM serializer, which puts attribute values in double
 * quotes, safe inside Markdown. A blank line would end the HTML block, and the
 * rest of it, chips included, would be read as Markdown.
 */
export function encodeHtmlForMarkdown(html: string): string {
  return html.replace(/<(?:"[^"]*"|[^"<>])*>|[^<]+/g, (part) =>
    part.startsWith("<")
      ? part.replace(/"[^"]*"/g, (value) => toEntities(value, /[<>`\r\n]/g))
      : toEntities(part, /[`\r\n]/g)
  );
}

/**
 * Closes a block that was written as HTML. Only a blank line ends such a block
 * in Markdown, and a tight list writes none, so what follows would become part
 * of the HTML and lose its chips. This writes the blank line in the two cases
 * where the indentation of the next line does not end the block either.
 */
export function closeHtmlBlock(
  state: HtmlBlockSerializerState,
  node: ProseMirrorNode,
  parent: ProseMirrorNode | Fragment,
  index: number
): void {
  state.closeBlock(node);
  if (!state.inTightList) return;
  const siblings = Array.from({ length: parent.childCount }, (_, i) => parent.child(i));
  // An empty paragraph in between writes nothing, so every later list counts.
  const listFollows = siblings
    .slice(index + 1)
    .some(({ type }) => /^(bullet|ordered|task)List$/.test(type.name));
  // Markdown ends a list item that starts with a blank line, so the HTML then
  // stands outside the list, and the next item does not end it.
  const isBlank = ({ type, textContent }: ProseMirrorNode) =>
    type.name === "paragraph" && !textContent.trim();
  const startsBlank = index > 0 && isBlank(siblings[0]!);
  if (listFollows || startsBlank) state.flushClose(2);
}

/** Pipes hold one header row, no merged cells and one block per cell. */
function fitsPipeTable(table: ProseMirrorNode): boolean {
  let fits = true;
  table.forEach((row, _offset, rowIndex) =>
    row.forEach(({ type, attrs, childCount }) => {
      const inPlace = (type.name === "tableHeader") === (rowIndex === 0);
      if (!inPlace || attrs.colspan > 1 || attrs.rowspan > 1 || childCount > 1) fits = false;
    })
  );
  return fits;
}

/** The output of tiptap-markdown, which does not export its table serializer. */
function writePipeTable(state: TableMarkdownSerializerState, table: ProseMirrorNode): void {
  state.inTable = true;
  table.forEach((row, _rowOffset, rowIndex) => {
    state.write("| ");
    row.forEach((cell, _cellOffset, cellIndex) => {
      if (cellIndex) state.write(" | ");
      if (cell.firstChild?.textContent.trim()) state.renderInline(cell.firstChild);
    });
    state.write(" |");
    state.ensureNewLine();
    if (rowIndex === 0) {
      state.write(`| ${Array(row.childCount).fill("---").join(" | ")} |`);
      state.ensureNewLine();
    }
  });
  state.closeBlock(table);
  state.inTable = false;
}

const CHIP_SPAN =
  /(<span data-type="entityMention" data-id="([^"]*)" data-entity-type="([^"]*)">)[^<]*(?=<\/span>)/g;

export function serializeTableMarkdown(
  state: TableMarkdownSerializerState,
  node: ProseMirrorNode,
  parent: ProseMirrorNode | Fragment,
  index: number
): void {
  if (fitsPipeTable(node)) return writePipeTable(state, node);
  // The backend finds the raw token and the editor finds the span. Encoding comes
  // first, because after it no attribute value can pass for a chip.
  let html = encodeHtmlForMarkdown(
    getHTMLFromFragment(Fragment.from(node), node.type.schema)
  ).replace(CHIP_SPAN, (span: string, openTag: string, id: string, type: string) => {
    const target = entityMentionTarget(type, id);
    return target ? openTag + entityMentionToken(target) : span;
  });
  if (parent instanceof Fragment || parent.type === node.type.schema.topNodeType) {
    html = html.replace(/^<[^>]*>/, "$&\n").replace(/<\/[^>]*>$/, "\n$&");
  }
  state.write(html);
  closeHtmlBlock(state, node, parent, index);
}

/** The table extension with the serializer that keeps the chips in every table. */
export const markdownTable = Table.extend({
  addStorage() {
    return { ...this.parent?.(), markdown: { serialize: serializeTableMarkdown } };
  },
});
