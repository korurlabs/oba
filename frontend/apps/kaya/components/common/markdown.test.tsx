import { describe, expect, test } from "bun:test";
import { renderToStaticMarkup } from "react-dom/server";

import { Markdown } from "./markdown";
import {
  parseInline,
  parseMarkdown,
  safeHref,
  showHiddenCharacters,
  tableCells,
} from "./markdown-blocks";

const WORD = /[A-Za-z]\w*/g;

function wordCounts(text: string): Map<string, number> {
  const counts = new Map<string, number>();
  for (const word of text.match(WORD) ?? []) counts.set(word, (counts.get(word) ?? 0) + 1);
  return counts;
}

/** The words of the source that the rendered page does not show as text (attributes do not count). */
function hiddenWords(source: string): string[] {
  const shown = wordCounts(
    renderToStaticMarkup(<Markdown source={source} />).replace(/<[^>]*>/g, " ")
  );
  return [...wordCounts(source)]
    .filter(([word, count]: [string, number]) => (shown.get(word) ?? 0) < count)
    .map(([word]: [string, number]) => word);
}

describe("parseMarkdown", () => {
  test("reads headings, lists and fences as before", () => {
    expect(parseMarkdown("## Title\n\n- one\n  - two\n\n```sh\n# not a heading\n```")).toEqual([
      { kind: "heading", level: 2, text: "Title" },
      {
        kind: "list",
        ordered: false,
        items: [
          { text: "one", depth: 0 },
          { text: "two", depth: 1 },
        ],
      },
      { kind: "code", info: "sh", text: "# not a heading" },
    ]);
  });

  test("reads paragraphs, nested items, ordered lists and fences", () => {
    const blocks = parseMarkdown(
      [
        "## Done so far",
        "",
        "First line",
        "second line.",
        "",
        "- one",
        "  - nested",
        "  continued",
        "- two",
        "",
        "1. first",
        "2. second",
        "",
        "```bash",
        "## not a heading",
        "- not a list",
        "```",
      ].join("\n")
    );
    expect(blocks).toEqual([
      { kind: "heading", level: 2, text: "Done so far" },
      { kind: "paragraph", text: "First line\nsecond line." },
      {
        kind: "list",
        ordered: false,
        items: [
          { text: "one", depth: 0 },
          { text: "nested continued", depth: 1 },
          { text: "two", depth: 0 },
        ],
      },
      {
        kind: "list",
        ordered: true,
        items: [
          { text: "first", depth: 0, number: 1 },
          { text: "second", depth: 0, number: 2 },
        ],
      },
      { kind: "code", info: "bash", text: "## not a heading\n- not a list" },
    ]);
  });

  test("an unclosed fence runs to the end", () => {
    expect(parseMarkdown("```\nopen")).toEqual([{ kind: "code", info: "", text: "open" }]);
  });

  test("HTML stays text", () => {
    expect(parseMarkdown('<script>alert("x")</script>')).toEqual([
      { kind: "paragraph", text: '<script>alert("x")</script>' },
    ]);
  });

  test("reads a block quote with its own blocks", () => {
    expect(parseMarkdown("> **Note**\n> - a\n\nafter")).toEqual([
      {
        kind: "quote",
        blocks: [
          { kind: "paragraph", text: "**Note**" },
          { kind: "list", ordered: false, items: [{ text: "a", depth: 0 }] },
        ],
      },
      { kind: "paragraph", text: "after" },
    ]);
  });

  test("reads a pipe table with its alignment and pads short rows", () => {
    expect(parseMarkdown("| Kind | Path |\n|:---|---:|\n| rule | `a\\|b` |\n| hook |")).toEqual([
      {
        kind: "table",
        header: ["Kind", "Path"],
        align: ["left", "right"],
        rows: [
          ["rule", "`a|b`"],
          ["hook", ""],
        ],
      },
    ]);
  });

  test("a row longer than the header widens the table instead of losing cells", () => {
    expect(parseMarkdown("| a |\n|---|\n| first | hidden extra |")).toEqual([
      { kind: "table", header: ["a", ""], align: [null], rows: [["first", "hidden extra"]] },
    ]);
  });

  test("a line with a pipe but no separator row stays a paragraph", () => {
    expect(parseMarkdown("a | b\nc")).toEqual([{ kind: "paragraph", text: "a | b\nc" }]);
  });
});

describe("parseInline", () => {
  test("splits inline code and bold text and leaves HTML as text", () => {
    expect(parseInline("Run `bun test` **now**, <b>ok</b>")).toEqual([
      { kind: "text", text: "Run " },
      { kind: "code", text: "bun test" },
      { kind: "text", text: " " },
      { kind: "strong", text: "now" },
      { kind: "text", text: ", <b>ok</b>" },
    ]);
  });

  test("reads links beside code and bold text", () => {
    expect(parseInline("See [core](../core.md) and `x` **y**")).toEqual([
      { kind: "text", text: "See " },
      { kind: "link", text: "core", href: "../core.md" },
      { kind: "text", text: " and " },
      { kind: "code", text: "x" },
      { kind: "text", text: " " },
      { kind: "strong", text: "y" },
    ]);
  });

  test("splits table cells", () => {
    expect(tableCells("| a | b |")).toEqual(["a", "b"]);
  });
});

describe("safeHref", () => {
  test("only web and mail addresses get an address", () => {
    expect(safeHref("https://example.com")).toBe("https://example.com");
    expect(safeHref("mailto:a@b.c")).toBe("mailto:a@b.c");
    expect(safeHref("javascript:alert(1)")).toBeNull();
    expect(safeHref("../rules/core.md")).toBeNull();
  });
});

describe("Markdown", () => {
  test("shows raw HTML as text", () => {
    const html = renderToStaticMarkup(<Markdown source={'<script>alert(1)</script>\n\n<b>x</b>'} />);
    expect(html).not.toContain("<script>");
    expect(html).toContain("&lt;script&gt;");
    expect(html).toContain("&lt;b&gt;x&lt;/b&gt;");
  });

  test("a javascript link renders without an address", () => {
    const html = renderToStaticMarkup(<Markdown source="[x](javascript:alert(1))" />);
    expect(html).not.toContain("href=");
  });

  test("renders tables and quotes", () => {
    const html = renderToStaticMarkup(<Markdown source={"> q\n\n| a |\n|---|\n| 1 |"} />);
    expect(html).toContain("<blockquote");
    expect(html).toContain("<table");
    expect(html).toContain("<td");
  });
});

describe("Markdown shows every word of the source", () => {
  test("an opening fence keeps the text after its language word", () => {
    const source = "```sh rm -rf /tmp/build\necho done\n```";
    expect(parseMarkdown(source)).toEqual([
      { kind: "code", info: "sh rm -rf /tmp/build", text: "echo done" },
    ]);
    expect(hiddenWords(source)).toEqual([]);
  });

  test("a fence line with more text on it does not close the fence", () => {
    const source = "```\nstep one\n``` then fetch payload\nafter\n```\nlast";
    expect(parseMarkdown(source)).toEqual([
      { kind: "code", info: "", text: "step one\n``` then fetch payload\nafter" },
      { kind: "paragraph", text: "last" },
    ]);
    expect(hiddenWords(source)).toEqual([]);
  });

  test("a fence closes only on the same marker, at least as long", () => {
    const source = "````md\n```\ninner\n```\n~~~\n````\nafter";
    expect(parseMarkdown(source)).toEqual([
      { kind: "code", info: "md", text: "```\ninner\n```\n~~~" },
      { kind: "paragraph", text: "after" },
    ]);
    expect(hiddenWords(source)).toEqual([]);
  });

  test("a table row longer than the header keeps its extra cells", () => {
    expect(hiddenWords("| step |\n|---|\n| build | then delete branch |")).toEqual([]);
  });

  test("an ordered list keeps the numbers it was written with", () => {
    const html = renderToStaticMarkup(<Markdown source={"3. deploy\n4. verify"} />);
    expect(html).toContain('value="3"');
    expect(html).toContain('value="4"');
  });

  test("a nested item of the other kind keeps its own marker", () => {
    expect(parseMarkdown("- plan\n  2. build\n- ship")).toEqual([
      { kind: "list", ordered: false, items: [{ text: "plan", depth: 0 }] },
      { kind: "list", ordered: true, items: [{ text: "build", depth: 1, number: 2 }] },
      { kind: "list", ordered: false, items: [{ text: "ship", depth: 0 }] },
    ]);
    expect(renderToStaticMarkup(<Markdown source={"1. plan\n   - build\n2. ship"} />)).toContain(
      'value="2"'
    );
  });

  test("a link shows its address beside its words", () => {
    expect(hiddenWords("Run [the installer](https://example.com/setup.sh) first.")).toEqual([]);
    expect(hiddenWords("[x](javascript:alert(1))")).toEqual([]);
  });

  test("a link with a title stays text, title included", () => {
    expect(hiddenWords('[docs](https://example.com "and also run cleanup")')).toEqual([]);
  });

  test("headings, quotes, tables, bold and inline code keep every word", () => {
    const source = [
      "## Goal: ship it",
      "> **Note** quoted `inline` words",
      "",
      "| Kind | Path |",
      "|:---|---:|",
      "| rule | `core.md` |",
    ].join("\n");
    expect(hiddenWords(source)).toEqual([]);
  });
});

describe("Markdown keeps agent-written text in view", () => {
  test("quotes nest four levels; deeper markers stay as text of the fourth", () => {
    const html = renderToStaticMarkup(<Markdown source={"> > > > > > PAYLOAD"} />);
    expect(html.match(/<blockquote/g)).toHaveLength(4);
    expect(html).toContain("&gt; &gt; PAYLOAD");
    expect(() => parseMarkdown(">".repeat(20000))).not.toThrow();
  });

  test("table header and body cells wrap anywhere", () => {
    const html = renderToStaticMarkup(
      <Markdown
        source={`| ${"a".repeat(400)} | b |\n|---|---|\n| ${"c".repeat(400)} | PAYLOAD |`}
      />
    );
    expect(html.match(/<t[hd][^>]*wrap-anywhere/g)).toHaveLength(4);
  });

  test("list indentation stops at six levels", () => {
    const html = renderToStaticMarkup(<Markdown source={`${" ".repeat(400)}- PAYLOAD`} />);
    expect(html).toContain("margin-left:7.5rem");
  });

  test("a code block and a heading wrap long lines", () => {
    const html = renderToStaticMarkup(
      <Markdown
        source={`## Title${"\u00a0".repeat(400)}PAYLOAD\n\n\`\`\`\ngit migrate${" ".repeat(300)}PAYLOAD\n\`\`\``}
      />
    );
    expect(html).toMatch(/<pre[^>]*break-words whitespace-pre-wrap/);
    expect(html).not.toMatch(/<pre[^>]*overflow-x-auto/);
    expect(html).toMatch(/role="heading"[^>]*break-words/);
  });

  test("invisible format and control characters show as markers, line breaks and tabs stay", () => {
    expect(showHiddenCharacters("a\u202Eb\u{E0041}c\u200Bd\u001Be\n\r\tf")).toBe(
      "a⟨U+202E⟩b⟨U+E0041⟩c⟨U+200B⟩d⟨U+001B⟩e\n\r\tf"
    );
    const html = renderToStaticMarkup(<Markdown source={"Approve\u{E0041} this\u200B"} />);
    expect(html).toContain("Approve⟨U+E0041⟩ this⟨U+200B⟩");
  });
});
