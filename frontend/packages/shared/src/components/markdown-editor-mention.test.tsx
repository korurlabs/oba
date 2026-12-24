import { afterAll, afterEach, beforeAll, describe, expect, mock, test } from "bun:test";
import { GlobalRegistrator } from "@happy-dom/global-registrator";
import { QueryClientProvider } from "@tanstack/react-query";
import { Editor, type AnyExtension, type JSONContent } from "@tiptap/core";
import type { Session } from "next-auth";
import { SessionProvider } from "next-auth/react";
import { NextIntlClientProvider } from "next-intl";
import { act } from "react";
import { createRoot } from "react-dom/client";

import type { MentionKey } from "../features/mentions/schemas";
import { tokenizeMentions } from "../lib/mention-tokens";
import { readRuntimeConfig, setBrowserRuntimeConfig } from "../lib/runtime-config";
import en from "../locales/en.json";
import { makeQueryClient } from "../providers/query-client";
import { Locale } from "../types";

// Mocked before the editor is imported, so that no request can leave the test.
const actualApi = { ...(await import("../features/mentions/api")) };
mock.module("../features/mentions/api", () => ({
  ...actualApi,
  resolveMentions: async (_organizationId: string, items: MentionKey[]) => ({
    success: true,
    data: items.map((item) => ({ ...item, label: "Printer", app: "KAZAN", path: "/tickets/1" })),
  }),
}));
const { MarkdownEditor } = await import("./markdown-editor");

const ID = "0a1b2c3d-1111-2222-3333-444455556666";
const TICKET = `<#ticket:${ID}>`;
const USER = "<@ffffffff-1111-2222-3333-444455556666>";
const ESCAPED = `&lt;#ticket:${ID}&gt;`;
const CHIP_SPAN = `<span data-type="entityMention" data-id="${ID}" data-entity-type="ticket">`;
const FENCE = "```";
/** Code in which a fence would leave the token live. */
const CODE = `${FENCE}\n${TICKET}`;
const BT3 = "&#96;&#96;&#96;";
const SESSION = { user: { defaultOrganizationId: "org-a" }, expires: "" } as unknown as Session;

const actGlobal = globalThis as { IS_REACT_ACT_ENVIRONMENT?: boolean };
const previousActEnvironment = actGlobal.IS_REACT_ACT_ENVIRONMENT;

/** The extensions of the editor, by its value of `mentions`. */
const extensions = new Map<boolean, AnyExtension[]>();
const cleanups: (() => Promise<void>)[] = [];

beforeAll(async () => {
  GlobalRegistrator.register();
  actGlobal.IS_REACT_ACT_ENVIRONMENT = true;
  setBrowserRuntimeConfig(readRuntimeConfig());
  for (const mentions of [false, true]) {
    const { editor } = await mountEditor({ readOnly: true, mentions });
    extensions.set(mentions, editor.options.extensions);
  }
});

afterEach(async () => {
  for (const cleanup of cleanups.splice(0)) await cleanup();
});

afterAll(async () => {
  mock.module("../features/mentions/api", () => actualApi);
  actGlobal.IS_REACT_ACT_ENVIRONMENT = previousActEnvironment;
  await GlobalRegistrator.unregister();
});

/**
 * Mounts the component itself, so the tests cannot pass on a copy of its
 * extension list that has drifted from the one users save with. Only an editor
 * with mentions gets a session and a query client.
 */
async function mountEditor(first: EditorProps) {
  const container = document.body.appendChild(document.createElement("div"));
  const root = createRoot(container);
  const client = makeQueryClient();
  cleanups.push(async () => {
    await act(async () => root.unmount());
    client.clear();
    container.remove();
  });
  const render = (props: EditorProps) =>
    act(async () => {
      const editor = <MarkdownEditor value="" onChange={() => undefined} {...props} />;
      root.render(
        <NextIntlClientProvider locale={Locale.EN} messages={en} timeZone="UTC">
          {first.mentions ? (
            <SessionProvider session={SESSION} refetchOnWindowFocus={false}>
              <QueryClientProvider client={client}>{editor}</QueryClientProvider>
            </SessionProvider>
          ) : (
            editor
          )}
        </NextIntlClientProvider>
      );
      // Long enough for the answer of the mocked request to be drawn.
      await new Promise((resolve) => setTimeout(resolve, 20));
    });
  await render(first);
  const mounted = container.querySelector<HTMLElement & { editor?: Editor }>(".ProseMirror");
  if (!mounted?.editor) throw new Error("The Markdown editor did not mount");
  const chips = () =>
    [...container.querySelectorAll(".node-entityMention")].map((chip) => chip.textContent);
  return { container, editor: mounted.editor, render, chips };
}

type EditorProps = {
  value?: string;
  mentions?: boolean;
  readOnly?: boolean;
  inPlace?: boolean;
  onChange?: (markdown: string) => void;
};
type Content = string | JSONContent;
interface MarkdownStorage {
  getMarkdown(): string;
  parser: { md: { inline: { ruler: { __rules__: { name: string }[] } } } };
}

function openEditor(content: Content, mentions = true): Editor {
  const editor = new Editor({ extensions: extensions.get(mentions), content });
  cleanups.push(async () => editor.destroy());
  return editor;
}

const markdownStorage = ({ storage }: Editor) =>
  (storage as unknown as { markdown: MarkdownStorage }).markdown;

/** What the editor makes of a content, with its chips as tokens and each inline node's marks. */
function load(content: Content, mentions = true) {
  const editor = openEditor(content, mentions);
  const chips: string[] = [];
  const code: string[] = [];
  const inline: string[][] = [];
  editor.state.doc.descendants(({ type, attrs, textContent, marks, isInline }) => {
    if (isInline) inline.push([textContent, ...marks.map((mark) => mark.type.name)]);
    if (type.name === "codeBlock") code.push(textContent);
    if (type.name !== "entityMention") return;
    chips.push(attrs.type === "user" ? `<@${attrs.id}>` : `<#${attrs.type}:${attrs.id}>`);
  });
  const markdown = markdownStorage(editor).getMarkdown();
  return { chips, code, inline, html: editor.getHTML(), markdown };
}

/** What the editor saves for a stored text that is opened and not changed. */
const roundTrip = (content: Content, mentions = false) => load(content, mentions).markdown;

/** The tokens in which the backend finds a mention. */
const liveTokens = (markdown: string) =>
  tokenizeMentions(markdown).map(({ start, end }) => markdown.slice(start, end));

/**
 * Saves a content three times. Every time it must hold these chips, and what is
 * saved must mention the same targets to the backend. Gives the reloaded text.
 */
function expectSurvival(content: Content, tokens: string[]) {
  const first = load(content);
  const second = load(first.markdown);
  const third = load(second.markdown);
  for (const { chips, markdown, code } of [first, second, third]) {
    expect(chips).toEqual(tokens);
    expect(liveTokens(markdown)).toEqual(tokens);
    expect(code).toEqual(first.code);
  }
  expect(third.markdown).toBe(second.markdown);
  return { ...second, saved: first.markdown };
}

const node = (type: string, ...content: JSONContent[]): JSONContent => ({ type, content });
const doc = (...content: JSONContent[]) => node("doc", ...content);
const paragraph = (...content: JSONContent[]) => node("paragraph", ...content);
const row = (...cells: JSONContent[]) => node("tableRow", ...cells);
const cell = (...content: JSONContent[]) => node("tableCell", ...content);
function text(value: string, marks: string[] = []): JSONContent {
  return { type: "text", text: value, marks: marks.map((type) => ({ type })) };
}
function chip(token = TICKET, marks: string[] = []): JSONContent {
  const [, type = "user", id] = /^<[@#](?:(\w+):)?(.+)>$/.exec(token) ?? [];
  return { ...text(token, marks), type: "entityMention", attrs: { type, id, label: "Secret" } };
}
function codeBlock(code: string, language: string | null = "js"): JSONContent {
  return { ...node("codeBlock", text(code)), attrs: { language } };
}
function tightList(...items: JSONContent[][]): JSONContent {
  const content = items.map((item) => node("listItem", ...item));
  return { type: "bulletList", attrs: { tight: true }, content };
}

const IMAGE = { type: "image", attrs: { src: "https://x.test/a.png", alt: "i" } };
const IMAGE_TAG = '<img src="https://x.test/a.png" alt="i" loading="lazy" decoding="async">';
/** Stored tables without a header row, which pipes cannot hold, and how text in one is saved. */
const htmlTable = (html: string) => `<table><tbody><tr><td>${html}</td></tr></tbody></table>`;
const savedTable = (html: string) =>
  `<table style="min-width: 25px;">\n<colgroup><col style="min-width: 25px;"></colgroup><tbody><tr><td><p>${html}</p></td></tr></tbody>\n</table>`;
const BACKTICK_IMAGE = '<img src="https://x.test/a.png" alt="a`b">';
const BACKTICK_LINK = '<a href="https://x.test/a`b" title="t`u">x</a>';
const LIST_IMAGE = '- a <img src="https://x.test/a.png" alt="i">\n  - b';

describe("without mentions, the saved Markdown stays as it is", () => {
  test.each([
    ["code with three backticks", "~~~js\na\n```\nb\n~~~", "```js\na\n```\nb\n```"],
    ["a code language with a backtick", "~~~a`b\nx\n~~~", "```a`b\nx\n```"],
    ["an HTML table without a header row", htmlTable("a`b"), savedTable("a`b")],
    ["an image with a backtick", BACKTICK_IMAGE, IMAGE_TAG.replace('"i"', '"a`b"')],
    ["an image in a tight list, before a nested list", LIST_IMAGE, `- a\n\n  ${IMAGE_TAG}\n  - b`],
    ["a link with backticks", BACKTICK_LINK, '[x](https://x.test/a`b "t`u")'],
  ])("%s", (_name, stored, saved) => {
    expect(roundTrip(stored)).toBe(saved);
  });
});

test.each([
  [`~~~js\na\n${FENCE}\nb\n~~~`, `<pre><code class="language-js">a&#10;${BT3}&#10;b</code></pre>`],
  ["~~~a`b\nx\n~~~", `${FENCE}\nx\n${FENCE}`],
  [`~~~a${FENCE}${TICKET}\nx\n~~~`, `${FENCE}\nx\n${FENCE}`],
  [
    doc(codeBlock(FENCE, 'x" onclick="y')),
    `<pre><code class="language-x&#34; onclick=&#34;y">${BT3}</code></pre>`,
  ],
  [htmlTable("a`b"), savedTable("a&#96;b")],
  [BACKTICK_IMAGE, IMAGE_TAG.replace('"i"', '"a&#96;b"')],
  [LIST_IMAGE, `- a\n\n  ${IMAGE_TAG}\n\n  - b`],
  [BACKTICK_LINK, '[x](https://x.test/a%60b "t&#96;u")'],
])("with mentions, %j is saved in a safe form", (stored, saved) => {
  expect(roundTrip(stored, true)).toBe(saved);
});

describe("chips and their tokens", () => {
  const types = ["ticket", "compliance_policy", "relation", "document", "kalkan_page"];
  test.each([USER, ...types.map((type) => `<#${type}:${ID}>`)])("%s has no label", (token) => {
    expect(expectSurvival(`a ${token} b`, [token]).saved).toBe(`a ${token} b`);
    const { markdown, html } = load(doc(paragraph(chip(token))));
    expect(markdown).toBe(token);
    expect(html).toContain('data-type="entityMention"');
    expect(html).not.toMatch(/Secret|label/);
  });

  const cases: [name: string, stored: string, tokens: string[], saved?: string][] = [
    ["the older form", `<#${ID}>`, [TICKET], TICKET],
    ["a heading", `# ${TICKET}`, [TICKET]],
    ["a list", `- ${TICKET}\n- ${USER}`, [TICKET, USER]],
    ["a task item", `- [ ] ${TICKET}`, [TICKET]],
    ["a quote", `> ${TICKET}`, [TICKET]],
    ["bold", `**${TICKET}**`, [TICKET]],
    ["link text", `[a ${TICKET}](https://x.test)`, [TICKET]],
    ["a pipe cell of its own", `| a |\n| --- |\n| ${TICKET} |\n`, [TICKET]],
    ["inline code", `\`${TICKET}\``, []],
    ["fenced code", `${FENCE}js\n${TICKET}\n${FENCE}`, []],
    ["a token after a backslash", `\\${TICKET}`, [], ESCAPED],
    ["a token in entities", ESCAPED, []],
    ["broadcasts", "<@everyone> <@here>", [], "&lt;@everyone&gt; &lt;@here&gt;"],
  ];
  test.each(cases)("%s", (_name, stored, tokens, saved = stored) => {
    expect(expectSurvival(stored, tokens).saved).toBe(saved);
  });

  test("the parser rule is added once for several parses", () => {
    const editor = openEditor(TICKET);
    editor.commands.setContent(`a ${TICKET}`);
    const { __rules__: rules } = markdownStorage(editor).parser.md.inline.ruler;
    expect(rules.filter(({ name }) => name === "entityMention")).toHaveLength(1);
  });

  test.each([
    ["a bad id", "x", "ticket"],
    ["an unknown type", ID, "nope"],
    ["an inherited member as type", ID, "constructor"],
    ["a broadcast", "everyone", "user"],
  ])("%s gives no chip and no token", (_name, id, type) => {
    const span = CHIP_SPAN.replace(ID, id).replace('"ticket"', `"${type}"`);
    expect(load(`a ${span}z</span>`)).toMatchObject({ chips: [], markdown: "a z" });
    const invalid = { ...chip(), attrs: { type, id } };
    expect(roundTrip(doc(paragraph(text("a"), invalid)), true)).toBe("a");
  });

  test("other attributes of a valid span change nothing", () => {
    const extra = ' id="x" type="user" label="Secret" data-label="Secret">';
    const editor = openEditor(`a ${CHIP_SPAN.slice(0, -1)}${extra}z</span> b`);
    expect(editor.state.doc.nodeAt(3)?.attrs).toEqual({ type: "ticket", id: ID, label: null });
    expect(markdownStorage(editor).getMarkdown()).toBe(`a ${TICKET} b`);
  });
});

// `#` stands for the chip, or for the emphasis that holds it.
describe.each(["bold", "italic", "strike", "bold italic"])("a chip in %s", (names) => {
  const marks = names.split(" ");
  test.each(["#", "a#", "#b", "a#b", "a # b"])(
    "placed as %s keeps its token and marks",
    (place) => {
      const [before = "", after = ""] = place.split("#");
      for (const emphasized of ["#", "x #", "# y", "x#y"]) {
        const [left = "", right = ""] = emphasized.split("#");
        const parts = [text(before), text(left, marks), chip(TICKET, marks)];
        parts.push(text(right, marks), text(after));
        const content = doc(paragraph(...parts.filter((part) => part.text)));
        expect(expectSurvival(content, [TICKET]).inline).toEqual(load(content).inline);
      }
    }
  );
});

// `@` stands for the chip. Only a letter that would break its emphasis is an entity.
test.each([
  "&#119808;**@**&#50; &#49;**@**&#769; &#173;**@**&#173;",
  "e&#769;~~@~~😀 a.*@*, b",
  "**@**\\\nb **@** b",
  "**b**@**b** **@***@**a*** **b@b** ~~@~~**𝐀**`c`",
  "***@*&#98;** **@***&#105;t*s **@**&#120;**y**",
  "***&#105;****@*",
  "~~@~~*1*ab ~~@~~*&#98;* c",
  "<https://x.test/a>**@** a[@](https://x.test)b",
  "[&#97;**@**](https://x.test) *@[@](https://x.test)*&#98;",
  "| &#97;**@** |\n| --- |\n| ~~@~~&#98; |\n",
])("emphasis is saved as %s", (form) => {
  const stored = form.replaceAll("@", TICKET);
  expect(expectSurvival(stored, liveTokens(stored)).saved).toBe(stored);
});

describe.each([true, false])("links, with mentions %p", (mentions) => {
  const url = `https://x.test/%3C#ticket:${ID}%3E`;
  test.each([
    [`[x](<https://x.test/${ESCAPED}>)`, `[x](${url})`],
    [`[x](https://x.test "${TICKET}")`, `[x](https://x.test "${ESCAPED}")`],
    [`<a href="https://x.test/${TICKET}" title="${TICKET}">x</a>`, `[x](${url} "${ESCAPED}")`],
    ["<https://x.test/a>", "<https://x.test/a>"],
    ['[x](https://x.test/a\\(b\\) "a \\"q\\"")', '[x](https://x.test/a\\(b\\) "a \\"q\\"")'],
  ])("%s is saved without a live token", (stored, saved) => {
    expect(roundTrip(stored, mentions)).toBe(saved);
    expect(liveTokens(saved)).toEqual([]);
    expect(load(saved, mentions)).toMatchObject({ chips: [], markdown: saved });
  });

  test("a stored tag renders only the fixed attributes", () => {
    const stored = '<a href="https://x.test" class="fixed" rel="opener" target="_self">x</a>';
    expect(load(stored, mentions).html).toBe(
      '<p><a target="_blank" rel="noopener noreferrer" class="text-primary underline cursor-pointer" href="https://x.test">x</a></p>'
    );
  });
});

test.each([
  ["after a line of backticks", `~~~js\na\n${CODE}\n~~~`, `a\n${CODE}`],
  ["after a leading newline", `~~~js\n\n${CODE}\n~~~`, `\n${CODE}`],
  ["without a language", doc(codeBlock(CODE, null)), CODE],
  ["in a list item", `- a\n\n  ~~~js\n  ${FENCE}\n  ${TICKET}\n  ~~~\n- b`, CODE],
  ["beside HTML", `~~~js\n${CODE}&amp;<b>"\n~~~`, `${CODE}&amp;<b>"`],
])("a token in code %s is not live", (_name, stored, kept) => {
  expect(expectSurvival(stored, []).code).toEqual([kept]);
});

test.each([
  ["struck text after a quoted line", `> a\n>\n> ~~b~~ ${TICKET}`, ">\n> ~~b~~"],
  ["struck text after a break in a quote", `> a\\\n> ~~b~~ ${TICKET}`, "\\\n> ~~b~~"],
  ["leading spaces", doc(paragraph(text("    "), chip())), `&#32;&#32;&#32;&#32;${TICKET}`],
  ["a blank line in text", doc(paragraph(text("\n-  a\rc\n\n    "), chip())), `\\-  a c ${TICKET}`],
  ["a tab in a list", doc(tightList([paragraph(text("\ta"), chip())])), `- &#9;a${TICKET}`],
  ["a heading", doc(node("heading", text("a"), node("hardBreak"), text("    "), chip())), "a<br>"],
  ["a line break in a title", `[x](/a "b&#10;~~~")\n\n${TICKET}`, "b&#10;~~~"],
  ["breaks in an image", `<img src="/a" alt="b&#10;&#10;~~~">\n\n${TICKET}`, "b&#10;&#10;~~~"],
])("%s leaves a chip outside code", (_name, stored, saved) => {
  expect(expectSurvival(stored, [TICKET]).saved).toContain(saved);
});

test.each([
  ["a link title", `[x](https://x.test "a${FENCE}b")`, `title="a${FENCE}b"`],
  ["a link address", `[x](https://x.test/a${FENCE}b)`, 'href="https://x.test/a%60%60%60b"'],
  ["an image", `<img src="https://x.test/a.png" alt="a${FENCE}b">`, `alt="a${FENCE}b"`],
  ["a table", htmlTable(`<a href="https://x.test" title="${FENCE}">x</a>`), `title="${FENCE}"`],
])("backticks in %s do not silence a later chip", (_name, stored, kept) => {
  const { html, saved } = expectSurvival(`${stored}\n\n${TICKET}`, [TICKET]);
  expect(html).toContain(kept);
  expect(saved).not.toContain(FENCE);
});

describe("tables that pipes cannot hold", () => {
  const header = (colspan: number, ...content: JSONContent[]) =>
    row({ ...node("tableHeader", paragraph(...content)), attrs: { colspan } });
  const [ticket, user, a] = [paragraph(chip()), paragraph(chip(USER)), paragraph(text("a"))];
  const pipeMark = { type: "link", attrs: { href: "/", title: "|" } };
  const pipeLink = { ...text("a"), marks: [pipeMark] };
  const tall = { ...node("tableHeader", ticket), attrs: { rowspan: 2 } };
  test.each([
    ["no header row", [row(cell(paragraph(chip(), chip(USER))))]],
    ["merged cells", [header(2, chip()), row(cell(user), cell(a))]],
    ["merged rows", [row(tall, node("tableHeader", a)), row(cell(user))]],
    ["two blocks in a cell", [header(1, text("a")), row(cell(ticket, user))]],
    ["a longer body row", [header(1, text("a")), row(cell(ticket), cell(user))]],
    ["a list in a cell", [header(1, chip()), row(cell(tightList([user])))]],
    ["a pipe in text", [header(1, text("a|b"), chip()), row(cell(user))]],
    ["a pipe in code", [header(1, text("a|b", ["code"]), chip()), row(cell(user))]],
    ["a pipe in a link", [header(1, pipeLink, chip()), row(cell(user))]],
  ])("%s: chips keep their token and no picked label", (_name, rows) => {
    const { saved } = expectSurvival(doc(node("table", ...rows)), [TICKET, USER]);
    expect(saved).toStartWith("<table");
    expect(saved).toContain(`${CHIP_SPAN}${TICKET}</span>`);
    expect(saved).not.toMatch(/Secret|data-label/);
  });

  test.each([
    `<a href="https://x.test/${ESCAPED}">x</a>`,
    `<a href="https://x.test" title="${ESCAPED}">x</a>`,
    `<a href="https://x.test" title="${CHIP_SPAN.replace(/"/g, "&quot;")}z</span>">x</a>`,
    `<img src="https://x.test/${ESCAPED}">`,
    `<img src="https://x.test/a.png" alt="${ESCAPED}">`,
    `<img src="https://x.test/a.png" title="${ESCAPED}">`,
  ])("%s holds no live token", (content) => {
    expect(expectSurvival(htmlTable(content), []).html).toContain(ID);
  });

  test.each(["a\n\nb", `a\n${FENCE}\nb\n${TICKET}`])("code %j before a chip is kept", (code) => {
    const table = node("table", row(cell(codeBlock(code), ticket)));
    expect(expectSurvival(doc(table), [TICKET]).code).toEqual([code]);
  });

  test("text that looks like an attribute is kept", () => {
    const table = node("table", row(cell(paragraph(text('x="<y" '), chip()))));
    expect(expectSurvival(doc(table), [TICKET]).html).toContain('<p>x="&lt;y" <span');
  });
});

test.each([
  "a **b** *c* ~~d~~ **e *f***",
  "a**b**c",
  "~~~js\na\n~~~",
  `~~~js\n${TICKET}\n\nb\n~~~`,
  "~~~\n~~~",
  "- a\n\n  ~~~js\n  x\n  ~~~\n- b",
  htmlTable("<b>a</b> &amp; &lt;b&gt;"),
  `- a\n\n  ${htmlTable("x")}\n- b`,
  "| a | b |\n| --- | --- |\n| **x** | |\n| [l](https://x.test) | `c` |",
  "- a\n\n  | a |\n  | --- |\n  | b |\n- c",
])("%j is saved as without mentions", (stored) => {
  const saved = roundTrip(stored);
  expect(saved).not.toBe("");
  expect(roundTrip(stored, true)).toBe(saved);
});

describe("tight lists", () => {
  const [a, empty, item] = [paragraph(text("a")), paragraph(), [paragraph(chip())]];
  const [nested, table] = [tightList(item), node("table", row(cell(a)))];
  test.each([
    ["nested, after an image", tightList([a, IMAGE, nested])],
    ["nested, after an HTML table", tightList([a, table, nested])],
    ["nested, after an image and an empty paragraph", tightList([a, IMAGE, empty, nested])],
    ["after an item of an empty paragraph and an image", tightList([empty, IMAGE], item)],
    ["after an item of an empty paragraph, text and image", tightList([empty, a, IMAGE], item)],
    ["after an item of an empty paragraph, text and table", tightList([empty, a, table], item)],
  ])("a chip survives %s", (_name, list) => {
    expect(expectSurvival(doc(list), [TICKET]).saved).toMatch(/>\n\n *- <#/);
  });

  test("an empty paragraph after text adds no blank line", () => {
    const { saved } = expectSurvival(doc(tightList([a, empty, IMAGE], item)), [TICKET]);
    expect(saved).toEndWith(`${IMAGE_TAG}\n- ${TICKET}`);
  });

  test.each([true, false])("images are saved as today, with mentions %p", (mentions) => {
    const alone = `- \n\n${IMAGE_TAG}\n\n- b`;
    expect(roundTrip(`- ${IMAGE_TAG}\n- b`, mentions)).toBe(alone);
    expect(roundTrip(alone, mentions)).toBe(alone);
    const reloaded = JSON.stringify(openEditor(alone, mentions).getJSON());
    expect(reloaded.match(/"tight":\w+/g)).toEqual(['"tight":true', '"tight":true']);
    const afterText = roundTrip(`- a ${IMAGE_TAG}\n- b`, mentions);
    expect(afterText).toBe(`- a\n\n  ${IMAGE_TAG}\n- b`);
  });
});

test("Backspace after a chip removes the whole chip", () => {
  const editor = openEditor(`a ${TICKET}b`);
  editor.commands.setTextSelection(4);
  editor.commands.keyboardShortcut("Backspace");
  expect(editor.getText()).toBe("a b");
});

test("typing emphasis around a chip leaves the text before it", () => {
  const editor = openEditor(`word **${TICKET}`);
  const { view } = editor;
  editor.commands.setTextSelection(editor.state.doc.content.size - 1);
  for (const typed of "**") {
    const { from, to } = view.state.selection;
    const insert = () => view.state.tr.insertText(typed, from, to);
    if (!view.someProp("handleTextInput", (handle) => handle(view, from, to, typed, insert)))
      view.dispatch(insert());
  }
  expect(markdownStorage(editor).getMarkdown()).toBe(`word **${TICKET}**`);
});

describe("the mentions prop", () => {
  const [value, label] = [`a ${TICKET}`, "Printer"];

  test("a read-only text shows its labels without an edit", async () => {
    const { chips } = await mountEditor({ value, mentions: true, readOnly: true });
    expect(chips()).toEqual([label]);
  });

  test.each([true, false])("off needs no provider, read-only %p", async (readOnly) => {
    const { chips, container, editor } = await mountEditor({ value, readOnly });
    expect(chips()).toEqual([]);
    expect(container.textContent).toContain(value);
    expect(markdownStorage(editor).getMarkdown()).toBe(`a ${ESCAPED}`);
  });

  test.each([true, false])("a change after mount from %p does nothing", async (mentions) => {
    const { chips, editor, render } = await mountEditor({ value, mentions });
    await render({ value, mentions: !mentions });
    expect(editor.isDestroyed).toBe(false);
    expect(chips()).toEqual(mentions ? [label] : []);
    expect(markdownStorage(editor).getMarkdown()).toBe(mentions ? value : `a ${ESCAPED}`);
  });
});

describe("placeholders and code blocks in a stored text", () => {
  const KEPT = "Use &lt;KEY&gt; and &lt;your-name&gt; later";

  test.each([true, false])("a placeholder is shown and saved, mentions %p", (mentions) => {
    const { html, markdown } = load("Use <KEY> and <your-name> later", mentions);
    expect(html).toContain(KEPT);
    expect(markdown).toBe(KEPT);
    expect(roundTrip(markdown, mentions)).toBe(KEPT);
  });

  test("a placeholder that starts a line is kept", () => {
    expect(roundTrip("<KEY>\n\nafter")).toBe("&lt;KEY&gt;\n\nafter");
  });

  test("a name that no element can have is text, and is never asked of the browser", () => {
    const original = document.createElement.bind(document);
    document.createElement = ((name: string, options?: ElementCreationOptions) => {
      if (!/^[a-z][a-z0-9-]*$/i.test(name)) throw new Error(`InvalidCharacterError: ${name}`);
      return original(name, options);
    }) as typeof document.createElement;
    try {
      expect(roundTrip("<div>\nContact <john@x.com>\n</div>")).toContain("&lt;john@x.com&gt;");
      const lines = roundTrip("<KEY>\n<GET|POST> <key=value>");
      for (const name of ["KEY", "GET|POST", "key=value"]) {
        expect(lines).toContain(`&lt;${name}&gt;`);
      }
    } finally {
      Reflect.deleteProperty(document, "createElement");
    }
    expect(document.createElement("p").tagName).toBe("P");
  });

  test("a tag that is not HTML never becomes an element, whatever it holds", () => {
    const { html } = load('a <foo onclick="x()" title="<img src=x>">b</foo>');
    expect(html).not.toMatch(/<(foo|img)/);
    expect(html).toContain("&lt;foo onclick");
  });

  test("HTML the editor knows still works, also with a placeholder in an attribute", () => {
    expect(load("a <strong>b</strong>").inline).toEqual([["a "], ["b", "bold"]]);
    const image = roundTrip('<img src="https://x.test/a.png" alt="<KEY>" width="5">');
    expect(image).toContain("<img ");
    expect(image).toContain('width="5"');
  });

  test("a code block without a language stays without one", () => {
    for (const mentions of [true, false]) {
      expect(roundTrip(`${FENCE}\nls -l\n${FENCE}`, mentions)).toBe(`${FENCE}\nls -l\n${FENCE}`);
      expect(roundTrip(`${FENCE}bash\nls\n${FENCE}`, mentions)).toBe(`${FENCE}bash\nls\n${FENCE}`);
    }
  });

  test("a new code block starts with the default language", () => {
    const editor = openEditor("");
    editor.commands.setCodeBlock();
    expect(editor.getAttributes("codeBlock").language).toBe("json");
  });
});

describe("editing in place", () => {
  const LINK = "[Open](https://x.test/a)";

  test("reports a change of the text, not an update that leaves it as it is", async () => {
    const changes: string[] = [];
    const onChange = (markdown: string) => changes.push(markdown);
    const { editor } = await mountEditor({ value: "- one", inPlace: true, onChange });
    // The editor keeps an empty line after a list, which is not in the Markdown.
    act(() => void editor.commands.insertContentAt(editor.state.doc.content.size, "<p></p>"));
    expect(changes).toEqual([]);
    act(() => void editor.commands.insertContentAt(3, "x"));
    expect(changes).toHaveLength(1);
  });

  test.each([true, false])("a click opens a link only in place, in place %p", async (inPlace) => {
    const opened: unknown[][] = [];
    const original = window.open;
    window.open = ((...target: unknown[]) => opened.push(target)) as unknown as typeof window.open;
    try {
      const { container } = await mountEditor({ value: LINK, inPlace });
      const link = container.querySelector("a[href]");
      Object.defineProperty(link, "isContentEditable", { value: true });
      act(() => void link?.dispatchEvent(new MouseEvent("click", { bubbles: true })));
    } finally {
      window.open = original;
    }
    expect(opened).toEqual(inPlace ? [["https://x.test/a", "_blank", "noopener,noreferrer"]] : []);
  });

  test("a click on a member's chip inside a link opens nothing, one beside the chip does", async () => {
    const opened: unknown[] = [];
    const original = window.open;
    window.open = ((url: unknown) => opened.push(url)) as unknown as typeof window.open;
    try {
      const { container } = await mountEditor({
        value: `[a ${USER}](https://x.test/a)`,
        inPlace: true,
        mentions: true,
      });
      const chip = container.querySelector(".node-entityMention .cursor-default");
      const link = chip?.closest("a[href]");
      if (!chip || !link) throw new Error("No chip inside a link");
      Object.defineProperty(link, "isContentEditable", { value: true });
      const click = (target: Element) =>
        act(
          () =>
            void target.dispatchEvent(new MouseEvent("click", { bubbles: true, cancelable: true }))
        );
      click(chip);
      expect(opened).toEqual([]);
      // The editor itself cancels a click on a link, and the link opens all the same.
      link.addEventListener("click", (event) => event.preventDefault());
      click(link);
      expect(opened).toEqual(["https://x.test/a"]);
    } finally {
      window.open = original;
    }
  });

  test("a press on the toolbar leaves the focus in the text, one in the link popover does not", async () => {
    const { container, editor } = await mountEditor({ value: "text", inPlace: true });
    const press = (target: Element | null | undefined) => {
      if (!target) throw new Error("Nothing to press");
      const event = new MouseEvent("mousedown", { bubbles: true, cancelable: true });
      act(() => void target.dispatchEvent(event));
      return event.defaultPrevented;
    };
    const bold = container.querySelector(".lucide-bold")?.closest("button");
    expect(press(bold)).toBe(true);
    expect(press(bold?.parentElement)).toBe(true);
    const framed = await mountEditor({ value: "text" });
    expect(press(framed.container.querySelector(".lucide-bold")?.closest("button"))).toBe(false);

    act(() => void editor.commands.selectAll());
    const link = container.querySelector(".lucide-link, .lucide-link-2")?.closest("button");
    await act(async () => link?.click());
    const field = [...document.querySelectorAll("input")].find(
      (input) => !container.contains(input)
    );
    expect(press(field)).toBe(false);
  });
});
