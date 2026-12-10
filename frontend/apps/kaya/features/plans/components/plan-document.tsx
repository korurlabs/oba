"use client";

import {
  useEffect,
  useRef,
  useState,
  type KeyboardEvent,
  type ReactNode,
  type RefObject,
} from "react";
import { useTranslations } from "next-intl";

import { MarkdownBlockView } from "@/components/common/markdown";
import type { MarkdownBlock } from "@/components/common/markdown-blocks";
import { cn } from "@/lib/utils";

import {
  documentLines,
  documentRows,
  gutterKey,
  linesOf,
  quoteOf,
  rangeOf,
  rangeText,
  selectRow,
  type LineRange,
  type RowSelection,
} from "./line-selection";

export type PlanDocumentProps = {
  content: string;
  /** Lines that feedback on this version is anchored to. */
  anchoredLines?: ReadonlySet<number>;
  /** The comment form shown below the selected range; it gets the range and its quote. */
  renderForm: (args: {
    range: LineRange;
    quote: string;
    clear: () => void;
    textareaRef: RefObject<HTMLTextAreaElement | null>;
  }) => ReactNode;
};

const HEADING_TEXT: Readonly<Record<number, string>> = { 1: "text-lg", 2: "text-base" };

/**
 * The text size, line height and top padding of a block's first line, which
 * the gutter number's line copies so the number sits on that line.
 */
function firstLineOf(block: MarkdownBlock): string {
  if (block.kind === "heading") return HEADING_TEXT[block.level] ?? "text-sm";
  if (block.kind === "code") return "pt-3 text-xs leading-relaxed";
  if (block.kind === "table") return "pt-1 text-sm";
  return "text-sm leading-relaxed";
}

/**
 * Room around a row, given to the gutter and the text alike so the gutter
 * stays one unbroken column: a heading opens a new part of the plan, list
 * items stay close together.
 */
function rowSpacing(block: MarkdownBlock, first: boolean, last: boolean): string {
  return cn(
    block.kind === "list" ? "py-0.5" : "py-1",
    block.kind === "heading" && !first && "pt-5",
    first && "pt-3",
    last && "pb-3"
  );
}

/**
 * A version read as formatted blocks: headings, paragraphs, each list item,
 * tables, code blocks and quotes, each with the number of its first source
 * line in the gutter. Clicking a number selects its block, Shift-click
 * reaches a range of blocks, and the comment form opens below the last one.
 * The gutter also works by keyboard: arrows move, Shift and arrows extend,
 * Enter opens the form, Escape clears. Feedback stays anchored to the source
 * lines the blocks cover, and its quote is their source text. The text is
 * shown as text only. The caller keys it by version, so a selection never
 * outlives its version.
 */
export function PlanDocument({ content, anchoredLines, renderForm }: PlanDocumentProps) {
  const t = useTranslations("plans");
  const rows = documentRows(content);
  const [selection, setSelection] = useState<RowSelection | null>(null);
  const [focusRow, setFocusRow] = useState(1);
  const buttons = useRef<(HTMLButtonElement | null)[]>([]);
  const textarea = useRef<HTMLTextAreaElement>(null);
  // Enter asks for the form's focus; the textarea takes it once the form has rendered.
  const formFocusWanted = useRef(false);

  useEffect(() => {
    if (formFocusWanted.current && textarea.current !== null) {
      formFocusWanted.current = false;
      textarea.current.focus();
    }
  });

  const selected = selection === null ? null : rangeOf(selection);
  const range = selected === null ? null : linesOf(rows, selected);

  const moveFocus = (row: number) => {
    setFocusRow(row);
    buttons.current[row - 1]?.focus();
  };

  const onKeyDown = (event: KeyboardEvent<HTMLButtonElement>) => {
    const result = gutterKey({ selection, focusRow }, event.key, event.shiftKey, rows.length);
    if (result === null) return;
    event.preventDefault();
    setSelection(result.selection);
    if (result.focusRow !== focusRow) moveFocus(result.focusRow);
    if (result.openForm) formFocusWanted.current = true;
  };

  const clear = () => {
    setSelection(null);
    buttons.current[focusRow - 1]?.focus();
  };

  if (rows.length === 0) {
    return (
      <p className="text-muted-foreground rounded-md border px-4 py-6 text-sm">
        {t("document.empty")}
      </p>
    );
  }

  return (
    <div className="bg-card rounded-md border" role="group" aria-label={t("document.label")}>
      {rows.map((block: MarkdownBlock, index: number) => {
        const row = index + 1;
        const spacing = rowSpacing(block, index === 0, index === rows.length - 1);
        const isSelected = selected !== null && row >= selected.start && row <= selected.end;
        const anchored =
          anchoredLines !== undefined &&
          [...anchoredLines].some(
            (line: number) => line >= block.lines.start && line <= block.lines.end
          );
        const lines = rangeText(t, block.lines);
        return (
          <div key={row}>
            <div className={cn("flex", isSelected && "bg-info-light")}>
              <button
                type="button"
                ref={(node: HTMLButtonElement | null) => {
                  buttons.current[index] = node;
                }}
                data-row={row}
                tabIndex={row === focusRow ? 0 : -1}
                aria-pressed={isSelected}
                aria-label={anchored ? t("document.hasFeedback", { range: lines }) : lines}
                className={cn(
                  "text-muted-foreground hover:text-foreground focus-visible:ring-ring/50 flex w-14 shrink-0 cursor-pointer justify-end border-r px-2 outline-none select-none focus-visible:ring-[3px]",
                  spacing,
                  isSelected && "text-foreground",
                  anchored && "border-r-warning-text border-r-2 font-semibold"
                )}
                onClick={(event) => {
                  setSelection(selectRow(selection, row, event.shiftKey));
                  setFocusRow(row);
                }}
                onKeyDown={onKeyDown}
              >
                <span className={firstLineOf(block)}>
                  <span className="text-xs tabular-nums">{block.lines.start}</span>
                </span>
              </button>
              <div
                className={cn(
                  "text-foreground/90 min-w-0 flex-1 px-4 text-sm leading-relaxed",
                  spacing,
                  // Prose keeps a reading measure; tables and code take the width they need.
                  block.kind !== "table" && block.kind !== "code" && "max-w-[72ch]"
                )}
              >
                <MarkdownBlockView block={block} />
              </div>
            </div>
            {range !== null && row === selected?.end && (
              <div className="bg-muted/40 border-y px-4 py-3 text-sm">
                {renderForm({
                  range,
                  quote: quoteOf(documentLines(content), range),
                  clear,
                  textareaRef: textarea,
                })}
              </div>
            )}
          </div>
        );
      })}
    </div>
  );
}
