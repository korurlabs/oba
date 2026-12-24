import { afterAll, beforeEach, describe, expect, mock, test } from "bun:test";
import { renderToStaticMarkup } from "react-dom/server";
import { NextIntlClientProvider } from "next-intl";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import shared from "@oba/shared/locales/en.json";
import en from "@/locales/en.json";
import { emptyPageFormValues } from "../schemas/page-form";

// The form, its fields and the messages are real. The real editor loads
// Tiptap lazily in the browser only, so a stand-in records what the form
// hands it.
type EditorProps = { name?: string; mentions?: boolean };

let editors: EditorProps[];

const actualEditor = { ...(await import("@oba/shared/components/markdown-editor-lazy")) };

mock.module("@oba/shared/components/markdown-editor-lazy", () => ({
  ...actualEditor,
  MarkdownEditor: (props: EditorProps) => {
    editors.push(props);
    return <div data-editor={props.name} />;
  },
}));

afterAll(() => {
  mock.module("@oba/shared/components/markdown-editor-lazy", () => actualEditor);
});

const { PageForm } = await import("./page-form");

// The shared fields and the upload hook read the shared messages.
const messages = { ...shared, ...en };

beforeEach(() => {
  editors = [];
});

describe("page form body editors", () => {
  test("a new page can mention from its Turkish and its English body", () => {
    renderToStaticMarkup(
      <QueryClientProvider client={new QueryClient()}>
        <NextIntlClientProvider locale="en" messages={messages} timeZone="UTC">
          <PageForm
            mode="create"
            initialValues={emptyPageFormValues("")}
            initialLocale="EN"
            isPending={false}
            onSubmit={() => undefined}
          />
        </NextIntlClientProvider>
      </QueryClientProvider>
    );

    expect(editors.map(({ name, mentions }) => ({ name, mentions }))).toEqual([
      { name: "translations.TR.body", mentions: true },
      { name: "translations.EN.body", mentions: true },
    ]);
  });
});
