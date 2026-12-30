/**
 * Selecting a plan's blocks in the document gutter, by pointer or keyboard.
 * The document shows a version as rows: a heading, a paragraph, a list item,
 * a table, a code block or a quote each. A selection runs over rows: the
 * anchor is the row it started at, the focus the row it reaches to, and the
 * range is the two in order. Feedback stays anchored to the version's source
 * lines, from the first selected row's first line to the last one's last
 * line. Rows and lines count from 1.
 */

import {
  parseMarkdown,
  showHiddenCharacters,
  type ListItem,
  type MarkdownBlock,
} from "@/components/common/markdown-blocks";

import { PLAN_LIMITS } from "../schemas";
import type { PlansTranslator } from "./plan-data";

export type RowSelection = { anchor: number; focus: number };

/** The first and last selected row, both included. */
export type RowRange = { start: number; end: number };

/** The first and last source line, both included. */
export type LineRange = { start: number; end: number };

/** The selected rows in order. */
export function rangeOf(selection: RowSelection): RowRange {
  return {
    start: Math.min(selection.anchor, selection.focus),
    end: Math.max(selection.anchor, selection.focus),
  };
}

/** A click selects one row; a Shift-click reaches from the current anchor to the clicked row. */
export function selectRow(
  selection: RowSelection | null,
  row: number,
  extend: boolean
): RowSelection {
  if (extend && selection !== null) return { anchor: selection.anchor, focus: row };
  return { anchor: row, focus: row };
}

/**
 * The rows of a version: each block of its Markdown, and each list item on
 * its own as a list of one, so it keeps its number or bullet and its depth.
 * Each row carries its source lines; blank lines between blocks belong to no
 * row. The text carries hidden-character markers, so it is for display only.
 */
export function documentRows(content: string): MarkdownBlock[] {
  return parseMarkdown(showHiddenCharacters(content)).flatMap(
    (block: MarkdownBlock): MarkdownBlock[] =>
      block.kind === "list"
        ? block.items.map((item: ListItem) => ({ ...block, items: [item], lines: item.lines }))
        : [block]
  );
}

/** The source lines that the selected rows cover. */
export function linesOf(rows: readonly MarkdownBlock[], selected: RowRange): LineRange {
  return {
    start: rows[selected.start - 1]?.lines.start ?? 1,
    end: rows[selected.end - 1]?.lines.end ?? 1,
  };
}

export type GutterState = {
  selection: RowSelection | null;
  /** The gutter row that holds the keyboard focus. */
  focusRow: number;
};

export type GutterKeyResult = GutterState & {
  /** The comment form should take the focus. */
  openForm: boolean;
};

/**
 * What a key does in the gutter: arrows move the focus, Shift and an arrow
 * extend the selection to the moved focus, Space selects the focused row,
 * Enter opens the comment form on the selection (or on the focused row) and
 * Escape clears it. Null for a key the gutter leaves alone.
 */
export function gutterKey(
  state: GutterState,
  key: string,
  shift: boolean,
  rowCount: number
): GutterKeyResult | null {
  const clamp = (row: number): number => Math.min(Math.max(row, 1), Math.max(rowCount, 1));
  switch (key) {
    case "ArrowDown":
    case "ArrowUp": {
      const focusRow = clamp(state.focusRow + (key === "ArrowDown" ? 1 : -1));
      if (!shift) return { selection: state.selection, focusRow, openForm: false };
      const anchor = state.selection?.anchor ?? state.focusRow;
      return { selection: { anchor, focus: focusRow }, focusRow, openForm: false };
    }
    case " ":
      return {
        selection: selectRow(state.selection, state.focusRow, shift),
        focusRow: state.focusRow,
        openForm: false,
      };
    case "Enter":
      return {
        selection: state.selection ?? { anchor: state.focusRow, focus: state.focusRow },
        focusRow: state.focusRow,
        openForm: true,
      };
    case "Escape":
      return { selection: null, focusRow: state.focusRow, openForm: false };
    default:
      return null;
  }
}

/** The text of the selected lines, cut to the quote limit the server takes. */
export function quoteOf(lines: readonly string[], range: LineRange): string {
  const text = lines.slice(range.start - 1, range.end).join("\n");
  return text.length <= PLAN_LIMITS.quoteMax ? text : text.slice(0, PLAN_LIMITS.quoteMax);
}

/** "Line 4" or "Lines 4 to 9". */
export function rangeText(t: PlansTranslator, range: LineRange): string {
  return range.start === range.end
    ? t("document.line", { start: range.start })
    : t("document.lines", { start: range.start, end: range.end });
}

/** The lines of a version as the document numbers them. */
export function documentLines(content: string): string[] {
  const lines = content.replace(/\r\n/g, "\n").split("\n");
  if (lines.length > 1 && lines.at(-1) === "") lines.pop();
  return lines;
}
