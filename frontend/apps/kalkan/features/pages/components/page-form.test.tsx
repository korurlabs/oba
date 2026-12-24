import { afterAll, afterEach, beforeEach, describe, expect, mock, test } from "bun:test";
import type { ReactNode } from "react";
import { renderToStaticMarkup } from "react-dom/server";
import { NextIntlClientProvider } from "next-intl";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { cleanup, renderLive, type Screen } from "@oba/shared/testing/live-render";
import shared from "@oba/shared/locales/en.json";
import en from "@/locales/en.json";
import { emptyPageFormValues } from "../schemas/page-form";

// The form, its text fields and the messages are real. The real editor loads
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

// The tabs and the checkbox measure real elements, which the test document does
// not have. Plain elements stand in for them; the fields around them are real.
const actualTabs = { ...(await import("@oba/ui/sky/tabs")) };
const actualForm = { ...(await import("@oba/shared/features/form")) };
const Plain = ({ children }: { children?: ReactNode }) => <div>{children}</div>;

mock.module("@oba/ui/sky/tabs", () => ({
  ...actualTabs,
  Tabs: Plain,
  TabsList: Plain,
  TabsTrigger: Plain,
  TabsContent: Plain,
}));
mock.module("@oba/shared/features/form", () => ({
  ...actualForm,
  CheckboxField: () => null,
  SelectField: () => null,
}));

afterAll(() => {
  mock.module("@oba/ui/sky/tabs", () => actualTabs);
  mock.module("@oba/shared/features/form", () => actualForm);
  mock.module("@oba/shared/components/markdown-editor-lazy", () => actualEditor);
});

const { PageForm } = await import("./page-form");

// The shared fields and the upload hook read the shared messages.
const messages = { ...shared, ...en };

beforeEach(() => {
  editors = [];
});

afterEach(cleanup);

describe("page form title limit", () => {
  const warning = en.pageForm.errors.titleMax;
  let saved: number;

  async function open(storedTitle = "", mode: "create" | "edit" = "create"): Promise<Screen> {
    saved = 0;
    const empty = emptyPageFormValues("parent-1");
    const EN = { ...empty.translations.EN, title: storedTitle };
    return renderLive(
      <QueryClientProvider client={new QueryClient()}>
        <NextIntlClientProvider locale="en" messages={messages} timeZone="UTC">
          <PageForm
            mode={mode}
            initialValues={{
              ...empty,
              slug: "network",
              translations: { ...empty.translations, EN },
            }}
            initialLocale="EN"
            isPending={false}
            onSubmit={() => {
              saved += 1;
            }}
          />
        </NextIntlClientProvider>
      </QueryClientProvider>
    );
  }

  async function typeTitle(screen: Screen, title: string): Promise<void> {
    await screen.byAttribute("name", "translations.EN.title")[0]?.change(title);
    await screen.settle();
  }

  async function submit(screen: Screen): Promise<void> {
    await screen.byTag("form")[0]?.submit();
    await screen.settle();
  }

  test("saves a title of 50 characters without a warning", async () => {
    const screen = await open();
    await typeTitle(screen, "a".repeat(50));
    expect(screen.text()).not.toContain(warning);
    await submit(screen);
    expect(saved).toBe(1);
  });

  test("warns while typing past 50 characters, does not save, and clears once it fits", async () => {
    const screen = await open();
    await typeTitle(screen, "a".repeat(51));
    expect(screen.text()).toContain(warning);
    await submit(screen);
    expect(saved).toBe(0);
    await typeTitle(screen, "a".repeat(50));
    expect(screen.text()).not.toContain(warning);
  });

  test("still warns for a stored title over the limit after another field is discarded", async () => {
    const screen = await open("a".repeat(51), "edit");
    await screen.settle();
    expect(screen.text()).toContain(warning);
    await screen.byAttribute("name", "slug")[0]?.change("other");
    const discard = screen.byTag("button").find(({ text }) => text === en.pageForm.discard);
    expect(discard?.disabled).toBe(false);
    await discard?.click();
    await screen.settle();
    expect(screen.byAttribute("name", "slug")[0]?.value).toBe("network");
    expect(screen.text()).toContain(warning);
  });

  test("does not block typing past the limit", async () => {
    const screen = await open();
    const input = screen.byAttribute("name", "translations.EN.title")[0];
    expect(input).toBeDefined();
    expect(input?.attribute("maxlength")).toBeNull();
  });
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
