import { getHTMLFromFragment } from "@tiptap/core";
import { Table } from "@tiptap/extension-table";
import { Fragment, Mark, type Node as ProseMirrorNode } from "@tiptap/pm/model";
import { defaultMarkdownSerializer } from "prosemirror-markdown";

import { entityMentionTarget, entityMentionToken } from "./markdown-editor-mention";

// The backend finds mentions in the stored Markdown with patterns: it reads a
// token anywhere outside backticks, also where no reader sees it, and it reads
// everything after three backticks as code. These serializers therefore keep
// tokens and backticks out of the hidden parts of what the editor saves.

/** The parts of tiptap-markdown's serializer state that these serializers use. */
interface MarkdownSerializerState {
  /** The emphasis marks written so far; one without an `end` is still open. */
  inlines: { start: number; end?: number }[];
  inTable: boolean;
  inTightList: boolean;
  inAutolink?: boolean;
  write(content?: string): void;
  text(text: string, escape?: boolean): void;
  renderInline(node: ProseMirrorNode): void;
  ensureNewLine(): void;
  closeBlock(node: ProseMirrorNode): void;
  flushClose(size: number): void;
}

type HtmlBlockState = Pick<MarkdownSerializerState, "inTightList" | "closeBlock" | "flushClose">;

export type NodeSerializer<State = MarkdownSerializerState> = (
  state: State,
  node: ProseMirrorNode,
  parent: ProseMirrorNode | Fragment,
  index: number
) => void;

export function toEntities(text: string, characters: RegExp): string {
  return text.replace(characters, (character) => `&#${character.codePointAt(0)};`);
}

/**
 * The default link serializer, with `<` and `>` encoded in the address and the
 * title, so that neither can hold a mention token. An editor with mentions also
 * encodes backticks and line breaks, which can turn the text after them into code.
 */
export function linkMarkdownSerializer({ encodeBackticks }: { encodeBackticks: boolean }) {
  const link = defaultMarkdownSerializer.marks.link!;
  const defaultClose = link.close as Exclude<typeof link.close, string>;

  const close: typeof defaultClose = (state, mark, parent, index) => {
    const hidden = encodeBackticks ? /[<>`\r\n]/g : /[<>]/g;
    const href = (mark.attrs.href as string).replace(hidden, encodeURIComponent);
    let title = (mark.attrs.title as string | null)?.replace(/</g, "&lt;").replace(/>/g, "&gt;");
    if (encodeBackticks && title) title = toEntities(title, /[`\r\n]/g);
    return defaultClose(state, mark.type.create({ ...mark.attrs, href, title }), parent, index);
  };
  return { ...link, close };
}

/**
 * Writes a code block as a fence, or as one line of HTML when the code holds
 * three backticks. A longer fence would not do: for the backend, any three
 * backticks end the code, and a token after them would become a mention.
 */
export const serializeCodeBlockMarkdown: NodeSerializer = (state, node) => {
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
};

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
export const closeHtmlBlock: NodeSerializer<HtmlBlockState> = (state, node, parent, index) => {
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
};

/** Pipes hold rows of one length, one header row, and one paragraph without a pipe per cell. */
function fitsPipeTable(table: ProseMirrorNode): boolean {
  let fits = true;
  table.forEach((row, _offset, rowIndex) => {
    if (row.childCount !== table.firstChild?.childCount) fits = false;
    row.forEach(({ type, attrs, childCount, firstChild: block }) => {
      const inPlace = (type.name === "tableHeader") === (rowIndex === 0);
      if (!inPlace || attrs.colspan > 1 || attrs.rowspan > 1 || childCount > 1) fits = false;
      // A link holds its address and title in its mark.
      const written = JSON.stringify(block?.children.map(({ text, marks }) => [text, marks]));
      if (block?.type.name !== "paragraph" || written.includes("|")) fits = false;
    });
  });
  return fits;
}

/** The output of tiptap-markdown, which does not export its table serializer. */
function writePipeTable(state: MarkdownSerializerState, table: ProseMirrorNode): void {
  state.inTable = true;
  table.forEach((row, _rowOffset, rowIndex) => {
    state.write("| ");
    row.forEach((cell, _cellOffset, cellIndex) => {
      if (cellIndex) state.write(" | ");
      if (cell.firstChild?.textContent.trim()) state.renderInline(cell.firstChild);
    });
    state.write(" |");
    state.ensureNewLine();
    if (rowIndex === 0) state.write(`| ${Array(row.childCount).fill("---").join(" | ")} |\n`);
  });
  state.closeBlock(table);
  state.inTable = false;
}

const CHIP_SPAN =
  /(<span data-type="entityMention" data-id="([^"]*)" data-entity-type="([^"]*)">)[^<]*(?=<\/span>)/g;

const serializeTableMarkdown: NodeSerializer = (state, node, parent, index) => {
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
};

/** The table extension with the serializer that keeps the chips in every table. */
export const markdownTable = Table.extend({
  addStorage() {
    return { ...this.parent?.(), markdown: { serialize: serializeTableMarkdown } };
  },
});

const isEmphasis = ({ type }: Mark) => /^(bold|italic|strike)$/.test(type.name);
const FIRST_LETTER = /^[\p{L}\p{M}\p{N}\p{Cf}]/u;
const LAST_LETTER = /[\p{L}\p{M}\p{N}\p{Cf}]$/u;

/**
 * Serializers that replace those of tiptap-markdown, by node name. The library puts
 * emphasis before the `> ` that a new line in a quote still needs, and `~~` then
 * makes a code fence. A `write` before the text puts the prefix first.
 */
export const LINE_SERIALIZERS: Record<string, NodeSerializer> = {
  paragraph(state, node) {
    const first = node.firstChild;
    const isCode = first?.marks[0]?.type.name === "code";
    const indent = /^[ \t\r\n]*/.exec((!isCode && first?.text) || "")![0];
    // As they are, four spaces or a tab would make code, and a break would hide a list marker.
    if (node.textContent.trim()) state.write(toEntities(indent.replace(/[\r\n]/g, ""), /[ \t]/g));
    state.renderInline(node.cut(indent.length));
    state.closeBlock(node);
  },
  hardBreak(state, node, parent, index) {
    let next = index + 1;
    while (parent.maybeChild(next)?.type === node.type) next++;
    // Breaks at the end of a block show nothing and are not saved.
    if (next === parent.childCount) return;
    const isHeading = "type" in parent && parent.type.name === "heading";
    state.write(state.inTable || isHeading ? "<br>" : "\\\n");
    state.write();
  },
  text(state, node, parent, index) {
    // Written as it is, a line break could start a code block or a table row.
    let text = node.text!.replace(/\s+/g, (space) => (/[\r\n]/.test(space) ? " " : space));
    for (const letter of [FIRST_LETTER, LAST_LETTER]) {
      const step = letter === FIRST_LETTER ? -1 : 1;
      const chip = parent.maybeChild(index + step);
      if (chip?.type.name !== "entityMention" || state.inAutolink) continue;
      // Emphasis that only starts after the chip can open before a letter.
      const touches = (mark: Mark) => isEmphasis(mark) && (step > 0 || !mark.isInSet(node.marks));
      if (!chip.marks.some(touches) || Mark.sameSet(chip.marks, node.marks)) continue;
      // Emphasis fails between a letter and a token, and works between an entity and a token.
      // On a single letter it would then fail at a letter on the other side of that letter.
      const isAlone = node.marks.some(isEmphasis) && /^.$/u.test(parent.child(index).text!);
      if (isAlone && letter.test(parent.maybeChild(index - step)?.text ?? "")) continue;
      if (letter.test(parent.child(index).text!)) text = toEntities(text, letter);
    }
    state.text(text.replace(/</g, "&lt;").replace(/>/g, "&gt;"));
  },
};
