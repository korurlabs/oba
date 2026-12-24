import { afterAll, beforeEach, describe, expect, mock, test } from "bun:test";
import { renderToStaticMarkup } from "react-dom/server";

// The real editor loads Tiptap lazily in the browser only, so a stand-in
// records what the body hands it.
type EditorProps = { value?: string; readOnly?: boolean; mentions?: boolean };

let editors: EditorProps[];

const actualEditor = { ...(await import("@oba/shared/components/markdown-editor-lazy")) };

mock.module("@oba/shared/components/markdown-editor-lazy", () => ({
  ...actualEditor,
  MarkdownEditor: (props: EditorProps) => {
    editors.push(props);
    return <div data-editor="" />;
  },
}));

afterAll(() => {
  mock.module("@oba/shared/components/markdown-editor-lazy", () => actualEditor);
});

const { PageMarkdownBody } = await import("./page-markdown-body");

const MARKDOWN = '# Review\n\nAsk **Ada** & "Bob" <today>.\n\n- one\n- two\n';

beforeEach(() => {
  editors = [];
});

describe("page Markdown body", () => {
  test("shows the stored Markdown unchanged, read-only and with its mentions", () => {
    const html = renderToStaticMarkup(<PageMarkdownBody markdown={MARKDOWN} label="Page text" />);

    expect(html).toContain('<section aria-label="Page text"><div data-editor="">');
    expect(editors).toHaveLength(1);
    expect(editors[0]).toMatchObject({ value: MARKDOWN, readOnly: true, mentions: true });
  });
});
