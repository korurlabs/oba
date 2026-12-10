import { describe, expect, test } from "bun:test";
import { createTranslator, type Messages } from "next-intl";

import en from "@/locales/en.json";

import {
  documentLines,
  documentRows,
  gutterKey,
  linesOf,
  quoteOf,
  rangeOf,
  rangeText,
  selectRow,
  type RowSelection,
} from "./line-selection";

describe("gutter selection by pointer", () => {
  test("a click selects one row", () => {
    expect(rangeOf(selectRow(null, 7, false))).toEqual({ start: 7, end: 7 });
  });

  test("a Shift-click reaches from the anchor, upwards too", () => {
    const first = selectRow(null, 40, false);
    expect(rangeOf(selectRow(first, 44, true))).toEqual({ start: 40, end: 44 });
    expect(rangeOf(selectRow(first, 36, true))).toEqual({ start: 36, end: 40 });
  });

  test("a plain click after a range starts over", () => {
    const range: RowSelection = { anchor: 40, focus: 44 };
    expect(rangeOf(selectRow(range, 12, false))).toEqual({ start: 12, end: 12 });
  });

  test("a Shift-click without a selection selects the clicked row", () => {
    expect(rangeOf(selectRow(null, 3, true))).toEqual({ start: 3, end: 3 });
  });
});

describe("gutter selection by keyboard", () => {
  test("Shift and arrows extend the range from the focused row, Enter opens the form", () => {
    let state = { selection: null as RowSelection | null, focusRow: 40 };
    for (let press = 0; press < 4; press += 1) {
      const next = gutterKey(state, "ArrowDown", true, 100);
      if (next === null) throw new Error("ArrowDown is a gutter key");
      state = next;
    }
    const entered = gutterKey(state, "Enter", false, 100);
    expect(entered?.openForm).toBe(true);
    expect(entered?.selection && rangeOf(entered.selection)).toEqual({ start: 40, end: 44 });
  });

  test("arrows alone move the focus and keep the selection", () => {
    const result = gutterKey(
      { selection: { anchor: 2, focus: 2 }, focusRow: 2 },
      "ArrowUp",
      false,
      10
    );
    expect(result).toEqual({ selection: { anchor: 2, focus: 2 }, focusRow: 1, openForm: false });
  });

  test("Shift and arrows reach from the selection's anchor, upwards too", () => {
    const moved = gutterKey(
      { selection: { anchor: 5, focus: 5 }, focusRow: 8 },
      "ArrowUp",
      true,
      10
    );
    expect(moved?.selection).toEqual({ anchor: 5, focus: 7 });
    const above = gutterKey(
      { selection: { anchor: 5, focus: 5 }, focusRow: 5 },
      "ArrowUp",
      true,
      10
    );
    expect(above?.selection && rangeOf(above.selection)).toEqual({ start: 4, end: 5 });
  });

  test("the focus stays within the document", () => {
    expect(gutterKey({ selection: null, focusRow: 1 }, "ArrowUp", false, 10)?.focusRow).toBe(1);
    expect(gutterKey({ selection: null, focusRow: 10 }, "ArrowDown", true, 10)?.focusRow).toBe(10);
  });

  test("Enter without a selection anchors the form to the focused row", () => {
    const result = gutterKey({ selection: null, focusRow: 5 }, "Enter", false, 10);
    expect(result?.selection).toEqual({ anchor: 5, focus: 5 });
  });

  test("Space selects the focused row and Escape clears the selection", () => {
    expect(gutterKey({ selection: null, focusRow: 6 }, " ", false, 10)?.selection).toEqual({
      anchor: 6,
      focus: 6,
    });
    expect(
      gutterKey({ selection: { anchor: 1, focus: 3 }, focusRow: 3 }, "Escape", false, 10)?.selection
    ).toBeNull();
  });

  test("other keys are left to the browser", () => {
    expect(gutterKey({ selection: null, focusRow: 1 }, "Tab", false, 10)).toBeNull();
  });
});

const PLAN = [
  "# Title", // 1
  "", // 2
  "Intro line", // 3
  "goes on.", // 4
  "", // 5
  "1. First step", // 6
  "   - nested detail", // 7
  "2. Second step", // 8
  "   continued", // 9
  "", // 10
  "```sh", // 11
  "bun test", // 12
  "```", // 13
  "", // 14
  "| a | b |", // 15
  "|---|---|", // 16
  "| 1 | 2 |", // 17
  "", // 18
  "> quoted", // 19
  "> still quoted", // 20
  "",
].join("\n");

describe("document rows", () => {
  test("each block is a row, each list item a row of its own, blank lines none", () => {
    const rows = documentRows(PLAN);
    expect(rows.map((row) => [row.kind, row.lines.start, row.lines.end])).toEqual([
      ["heading", 1, 1],
      ["paragraph", 3, 4],
      ["list", 6, 6],
      ["list", 7, 7],
      ["list", 8, 9],
      ["code", 11, 13],
      ["table", 15, 17],
      ["quote", 19, 20],
    ]);
    expect(rows.flatMap((row) => (row.kind === "list" ? row.items : []))).toEqual([
      { text: "First step", depth: 0, number: 1, lines: { start: 6, end: 6 } },
      { text: "nested detail", depth: 1, lines: { start: 7, end: 7 } },
      { text: "Second step continued", depth: 0, number: 2, lines: { start: 8, end: 9 } },
    ]);
  });

  test("a row range maps to the source lines of the gutter and their quote", () => {
    const rows = documentRows(PLAN);
    const lines = documentLines(PLAN);
    expect(lines).toHaveLength(20);
    const range = linesOf(rows, rangeOf(selectRow(selectRow(null, 5, false), 2, true)));
    expect(range).toEqual({ start: 3, end: 9 });
    expect(quoteOf(lines, range)).toBe(lines.slice(2, 9).join("\n"));
    expect(linesOf(rows, { start: 6, end: 6 })).toEqual({ start: 11, end: 13 });
  });

  test("Shift and arrows extend over rows, and the lines follow", () => {
    const rows = documentRows(PLAN);
    let state = { selection: null as RowSelection | null, focusRow: 1 };
    for (let press = 0; press < 2; press += 1) {
      state = gutterKey(state, "ArrowDown", true, rows.length) ?? state;
    }
    expect(state.selection && linesOf(rows, rangeOf(state.selection))).toEqual({
      start: 1,
      end: 6,
    });
  });

  test("the text shows hidden characters as markers on the same lines", () => {
    const [row] = documentRows("\n\nApprove\u200B this");
    expect(row).toEqual({
      kind: "paragraph",
      text: "Approve⟨U+200B⟩ this",
      lines: { start: 3, end: 3 },
    });
  });

  test("an empty version has no rows", () => {
    expect(documentRows("")).toEqual([]);
    expect(documentRows("\n\n")).toEqual([]);
  });
});

describe("quote and labels", () => {
  test("the quote is the selected lines, cut to 500 characters", () => {
    const lines = ["one", "two", "three", "x".repeat(600)];
    expect(quoteOf(lines, { start: 2, end: 3 })).toBe("two\nthree");
    expect(quoteOf(lines, { start: 3, end: 4 })).toHaveLength(500);
  });

  /** A range reads in the real English words as one line or as a span of lines. */
  test("a range reads as one line or a span", () => {
    const messages: Messages = en;
    const t = createTranslator({ locale: "en", messages, namespace: "plans" });
    expect(rangeText(t, { start: 4, end: 4 })).toBe("Line 4");
    expect(rangeText(t, { start: 40, end: 44 })).toBe("Lines 40 to 44");
  });

  test("a final newline adds no empty line", () => {
    expect(documentLines("a\nb\n")).toEqual(["a", "b"]);
    expect(documentLines("")).toEqual([""]);
  });
});
