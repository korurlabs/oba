/**
 * A small Markdown reader for handoffs and config files: headings, lists,
 * paragraphs, code fences, block quotes and pipe tables, with inline code,
 * bold text and links.
 *
 * The text comes from agents and members and may quote anything, HTML
 * included, so the result is plain data that the renderer turns into React
 * text nodes; nothing in it is ever interpreted as markup. People approve
 * plans and rules on pages that render through this reader, so every word of
 * the source stays in the result: what the reader does not understand is
 * shown as the text it is, never left out.
 *
 * Each block and list item names the source lines it was read from, so a
 * reader can point at a block and still mean the lines of the plan.
 */

export type InlinePart =
  | { kind: "text" | "code" | "strong"; text: string }
  | { kind: "link"; text: string; href: string };

export type TableAlign = "left" | "center" | "right" | null;

/** The first and last source line of a block, counted from 1; blank lines around it are left out. */
export type SourceLines = { start: number; end: number };

/** One list item; an ordered item keeps the number it was written with. */
export type ListItem = { text: string; depth: number; number?: number; lines: SourceLines };

export type MarkdownBlock = (
  | { kind: "heading"; level: number; text: string }
  | { kind: "paragraph"; text: string }
  | { kind: "list"; ordered: boolean; items: ListItem[] }
  | { kind: "code"; info: string; text: string }
  | { kind: "quote"; blocks: MarkdownBlock[] }
  | { kind: "table"; header: string[]; align: TableAlign[]; rows: string[][] }
) & { lines: SourceLines };

const HEADING = /^(#{1,6})\s+(.*)$/;
const LIST_ITEM = /^(\s*)([-*+]|\d{1,9}[.)])\s+(.*)$/;
const FENCE = /^\s*(`{3,}|~{3,})(.*)$/;
const QUOTE = /^\s{0,3}>\s?(.*)$/;
const TABLE_SEPARATOR = /^\s*\|?\s*:?-+:?\s*(\|\s*:?-+:?\s*)*\|?\s*$/;
const INDENT_PER_LEVEL = 2;
// Deeper quote markers stay in the text: each level indents, so unlimited nesting pushes text out of view.
const MAX_QUOTE_DEPTH = 4;
// Format and control characters other than line feed, carriage return and tab.
const HIDDEN_CHARACTER = /(?![\n\r\t])[\p{Cc}\p{Cf}]/gu;

/**
 * The text with every invisible format or control character written as a
 * visible marker such as `⟨U+202E⟩`. Zero-width, tag and bidi characters can
 * hide or reorder words an agent wrote, so a person approving the text must
 * see that they are there. Only for display: what is sent back stays as it is.
 */
export function showHiddenCharacters(text: string): string {
  return text.replace(
    HIDDEN_CHARACTER,
    (character: string) =>
      `⟨U+${(character.codePointAt(0) ?? 0).toString(16).toUpperCase().padStart(4, "0")}⟩`
  );
}

/** The cells of one pipe table row; an escaped pipe stays in its cell. */
export function tableCells(line: string): string[] {
  let row = line.trim();
  if (row.startsWith("|")) row = row.slice(1);
  if (row.endsWith("|") && !row.endsWith("\\|")) row = row.slice(0, -1);
  return row.split(/(?<!\\)\|/).map((cell: string) => cell.trim().replace(/\\\|/g, "|"));
}

function alignOf(cell: string): TableAlign {
  const left = cell.startsWith(":");
  const right = cell.endsWith(":");
  if (left && right) return "center";
  if (right) return "right";
  if (left) return "left";
  return null;
}

/**
 * Whether a line closes the fence that the marker opened. As in CommonMark,
 * only a line of the same character, at least as long, with nothing else but
 * whitespace closes it; any other line, "``` rm -rf" included, is code.
 */
function closesFence(line: string, marker: string): boolean {
  const run = line.trim();
  return run.length >= marker.length && run === (marker[0] ?? "`").repeat(run.length);
}

/** Whether a line and the next open a pipe table: a row with a pipe, then a separator row. */
function opensTable(line: string, next: string | undefined): boolean {
  return line.includes("|") && next !== undefined && TABLE_SEPARATOR.test(next) && next.includes("-");
}

/**
 * Splits Markdown into blocks. An unclosed fence runs to the end of the text.
 * Quotes nest up to four levels; deeper `>` lines are text of the fourth.
 * `firstLine` is the source line number of the text's first line.
 */
export function parseMarkdown(markdown: string, quoteDepth = 0, firstLine = 1): MarkdownBlock[] {
  const blocks: MarkdownBlock[] = [];
  const lines = markdown.replace(/\r\n/g, "\n").split("\n");
  const span = (from: number, to: number): SourceLines => ({
    start: firstLine + from,
    end: firstLine + to,
  });
  let paragraph: string[] = [];
  let paragraphStart = 0;

  const flushParagraph = (): void => {
    if (paragraph.length > 0) {
      blocks.push({
        kind: "paragraph",
        text: paragraph.join("\n"),
        // Every line that does not continue a paragraph ends it, so its lines follow each other.
        lines: span(paragraphStart, paragraphStart + paragraph.length - 1),
      });
      paragraph = [];
    }
  };

  for (let at = 0; at < lines.length; at += 1) {
    const line = lines[at] ?? "";
    const fence = FENCE.exec(line);
    if (fence) {
      flushParagraph();
      const marker = fence[1] ?? "```";
      const open = at;
      const body: string[] = [];
      at += 1;
      while (at < lines.length && !closesFence(lines[at] ?? "", marker)) {
        body.push(lines[at] ?? "");
        at += 1;
      }
      let last = Math.min(at, lines.length - 1);
      // An unclosed fence ends at its last written line, not on the blank lines after it.
      while (at === lines.length && last > open && (lines[last] ?? "").trim() === "") last -= 1;
      // The whole info string stays, not only its first word: the renderer shows it as the label.
      blocks.push({
        kind: "code",
        info: (fence[2] ?? "").trim(),
        text: body.join("\n"),
        lines: span(open, last),
      });
      continue;
    }
    if (line.trim() === "") {
      flushParagraph();
      continue;
    }
    const heading = HEADING.exec(line);
    if (heading) {
      flushParagraph();
      blocks.push({
        kind: "heading",
        level: (heading[1] ?? "#").length,
        text: (heading[2] ?? "").trim(),
        lines: span(at, at),
      });
      continue;
    }
    if (quoteDepth < MAX_QUOTE_DEPTH && QUOTE.test(line)) {
      flushParagraph();
      const open = at;
      const quoted: string[] = [];
      while (at < lines.length) {
        const match = QUOTE.exec(lines[at] ?? "");
        if (!match) break;
        quoted.push(match[1] ?? "");
        at += 1;
      }
      at -= 1;
      blocks.push({
        kind: "quote",
        // Each quoted line is one source line, so the inner blocks count on from the quote's first line.
        blocks: parseMarkdown(quoted.join("\n"), quoteDepth + 1, firstLine + open),
        lines: span(open, at),
      });
      continue;
    }
    if (paragraph.length === 0 && opensTable(line, lines[at + 1])) {
      const open = at;
      const header = tableCells(line);
      const align = tableCells(lines[at + 1] ?? "").map(alignOf);
      const rows: string[][] = [];
      at += 2;
      while (at < lines.length && (lines[at] ?? "").includes("|") && (lines[at] ?? "").trim()) {
        rows.push(tableCells(lines[at] ?? ""));
        at += 1;
      }
      at -= 1;
      // Every row gets the widest row's width, so a short row is padded and no cell is cut.
      const width = rows.reduce(
        (max: number, row: string[]) => Math.max(max, row.length),
        header.length
      );
      const pad = (cells: string[]): string[] =>
        Array.from({ length: width }, (_cell: unknown, index: number) => cells[index] ?? "");
      blocks.push({
        kind: "table",
        header: pad(header),
        align,
        rows: rows.map(pad),
        lines: span(open, at),
      });
      continue;
    }
    const item = LIST_ITEM.exec(line);
    if (item) {
      flushParagraph();
      const ordered = /\d/.test(item[2] ?? "");
      const depth = Math.floor((item[1] ?? "").replace(/\t/g, "  ").length / INDENT_PER_LEVEL);
      const last = blocks[blocks.length - 1];
      const entry: ListItem = ordered
        ? {
            text: item[3] ?? "",
            depth,
            number: Number.parseInt(item[2] ?? "", 10),
            lines: span(at, at),
          }
        : { text: item[3] ?? "", depth, lines: span(at, at) };
      // A list holds one kind of item, so a nested item of the other kind keeps its own marker.
      if (last?.kind === "list" && last.ordered === ordered) {
        last.items.push(entry);
        last.lines.end = entry.lines.end;
      } else {
        blocks.push({ kind: "list", ordered, items: [entry], lines: span(at, at) });
      }
      continue;
    }
    const last = blocks[blocks.length - 1];
    if (paragraph.length === 0 && last?.kind === "list" && /^\s+\S/.test(line)) {
      // An indented line under a list item continues that item.
      const lastItem = last.items[last.items.length - 1];
      if (lastItem !== undefined) {
        lastItem.text = `${lastItem.text} ${line.trim()}`;
        lastItem.lines.end = firstLine + at;
        last.lines.end = firstLine + at;
        continue;
      }
    }
    if (paragraph.length === 0) paragraphStart = at;
    paragraph.push(line.trim());
  }
  flushParagraph();
  return blocks;
}

// A link with a title is left as text, so the title is never hidden.
const INLINE = /`([^`]+)`|\*\*([^*]+)\*\*|\[([^\]]+)\]\(([^)\s]+)\)/g;

/** Splits one line of text into plain text, inline code, bold and link parts. */
export function parseInline(text: string): InlinePart[] {
  const parts: InlinePart[] = [];
  let from = 0;
  for (const match of text.matchAll(INLINE)) {
    const start = match.index ?? 0;
    if (start > from) {
      parts.push({ kind: "text", text: text.slice(from, start) });
    }
    if (match[1] !== undefined) {
      parts.push({ kind: "code", text: match[1] });
    } else if (match[2] !== undefined) {
      parts.push({ kind: "strong", text: match[2] });
    } else {
      parts.push({ kind: "link", text: match[3] ?? "", href: match[4] ?? "" });
    }
    from = start + match[0].length;
  }
  if (from < text.length) {
    parts.push({ kind: "text", text: text.slice(from) });
  }
  return parts;
}

/**
 * The address a link may open: a web or mail address as written. A relative
 * link points into the repository the file is delivered to, not into Skills,
 * and any other scheme (`javascript:`, `data:`) could run code, so neither
 * gets an address.
 */
export function safeHref(href: string): string | null {
  return /^(https?:\/\/|mailto:)/i.test(href.trim()) ? href.trim() : null;
}
