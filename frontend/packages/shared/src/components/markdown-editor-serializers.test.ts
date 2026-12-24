import { describe, expect, test } from "bun:test";
import { Fragment, Schema, type Node as ProseMirrorNode } from "@tiptap/pm/model";

import { closeHtmlBlock, encodeHtmlForMarkdown } from "./markdown-editor-serializers";

describe("encodeHtmlForMarkdown", () => {
  test.each([
    ["angle brackets in an attribute", '<a title="<#x>">b</a>', '<a title="&#60;#x&#62;">b</a>'],
    ["a backtick in an attribute", '<img alt="a```b">', '<img alt="a&#96;&#96;&#96;b">'],
    ["line breaks in an attribute", '<img alt="a\r\n\nb">', '<img alt="a&#13;&#10;&#10;b">'],
    ["every attribute of a tag", '<i a="<" b="`">c</i>', '<i a="&#60;" b="&#96;">c</i>'],
    ["backticks and line breaks in text", "<p>`a\r\n\nb</p>", "<p>&#96;a&#13;&#10;&#10;b</p>"],
    ["text before and after the tags", "`<br>\n", "&#96;<br>&#10;"],
    ["text that looks like an attribute", '<p>x="&lt;`"</p>', '<p>x="&lt;&#96;"</p>'],
    ["text after a > in an attribute", '<i a="x>y">`</i>', '<i a="x&#62;y">&#96;</i>'],
    ["text after a quote in a value", '<i a="x&quot;>">`</i>', '<i a="x&quot;&#62;">&#96;</i>'],
  ])("encodes %s", (_name, html, expected) => {
    expect(encodeHtmlForMarkdown(html)).toBe(expected);
  });

  test.each([
    "",
    "plain text",
    '<table style="width: 5px;"><tbody><tr><td colspan="2"><p>a &amp; b</p></td></tr></tbody></table>',
    '<p>x="&lt;#ticket:1&gt;" and "quoted"</p>',
    '<img alt="it\'s &quot;fine&quot;"><br>',
  ])("leaves %j as it is", (html) => {
    expect(encodeHtmlForMarkdown(html)).toBe(html);
  });

  test("stays fast for a large input", () => {
    const count = 50_000;
    const html = '<p a="<">x="&lt;`</p>'.repeat(count) + `<img alt="${"<".repeat(count)}">`;
    const start = performance.now();
    const encoded = encodeHtmlForMarkdown(html);
    // Far above one pass over the text, far below a new scan of the rest at each tag.
    expect(performance.now() - start).toBeLessThan(2_000);
    const image = `<img alt="${"&#60;".repeat(count)}">`;
    expect(encoded === '<p a="&#60;">x="&lt;&#96;</p>'.repeat(count) + image).toBe(true);
  });
});

const list = { group: "block", content: "block*" };
const inline = { group: "inline", inline: true };
const schema = new Schema({
  nodes: {
    doc: { content: "block*" },
    text: inline,
    chip: { ...inline, leafText: () => "\uFFFC" },
    paragraph: { group: "block", content: "inline*" },
    image: { group: "block" },
    bulletList: list,
    orderedList: list,
    taskList: list,
  },
});
const paragraph = (...content: ProseMirrorNode[]) => schema.node("paragraph", null, content);
const [empty, text] = [paragraph(), paragraph(schema.text("a"))];
const [image, bullets] = [schema.node("image"), schema.node("bulletList")];

/** The calls that closing the image among these siblings makes, in order. */
function close(
  siblings: ProseMirrorNode[],
  parent: ProseMirrorNode | Fragment,
  inTightList = true
) {
  const calls: unknown[] = [];
  const closeBlock = (node: ProseMirrorNode) => void calls.push(node);
  const flushClose = (size: number) => void calls.push(size);
  closeHtmlBlock({ inTightList, closeBlock, flushClose }, image, parent, siblings.indexOf(image));
  return calls;
}

describe("closeHtmlBlock", () => {
  test.each([
    ["a blank line before a bullet list", [text, image, bullets], [image, 2]],
    ["a blank line before an ordered list", [text, image, schema.node("orderedList")], [image, 2]],
    ["a blank line before a task list", [text, image, schema.node("taskList")], [image, 2]],
    ["a blank line before an empty paragraph and a list", [image, empty, bullets], [image, 2]],
    ["a blank line after an empty first block", [empty, image], [image, 2]],
    ["a blank line after only spaces", [paragraph(schema.text("  ")), image], [image, 2]],
    ["a blank line after an empty first block and text", [empty, text, image], [image, 2]],
    ["nothing more alone", [image], [image]],
    ["nothing more before an empty paragraph", [image, empty], [image]],
    ["nothing more after a list", [bullets, image, text], [image]],
    ["nothing more after text and an empty paragraph", [text, empty, image], [image]],
    ["nothing more after only a chip", [paragraph(schema.node("chip")), image], [image]],
  ])("writes %s", (_name, siblings, expected) => {
    const parent = schema.node("doc", null, siblings);
    expect(close(siblings, parent)).toEqual(expected);
    expect(close(siblings, parent.content)).toEqual(expected);
    expect(close(siblings, parent, false)).toEqual([image]);
  });
});
