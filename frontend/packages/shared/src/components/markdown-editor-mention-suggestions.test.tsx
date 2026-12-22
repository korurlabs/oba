import { afterAll, afterEach, beforeAll, beforeEach, expect, mock, spyOn, test } from "bun:test";
import { GlobalRegistrator } from "@happy-dom/global-registrator";
import { QueryClientProvider } from "@tanstack/react-query";
import type { Editor, JSONContent } from "@tiptap/core";
import type { Session } from "next-auth";
import { SessionProvider } from "next-auth/react";
import { NextIntlClientProvider } from "next-intl";
import { act, useState } from "react";
import { createRoot } from "react-dom/client";

import {
  MentionEntityTypeSchema,
  type MentionTarget,
  type MentionTargetParams,
} from "../features/mentions/schemas";
import { readRuntimeConfig, setBrowserRuntimeConfig } from "../lib/runtime-config";
import en from "../locales/en.json";
import { makeQueryClient } from "../providers/query-client";
import { Locale } from "../types";

// Registered before the editor is imported: the popover and the dialog look for a
// document when their modules load.
GlobalRegistrator.register();

type Answer = (params: MentionTargetParams) => Promise<{ success: boolean; data: MentionTarget[] }>;

const requests: (MentionTargetParams & { organizationId: string })[] = [];
let answer: Answer;

// Mocked before the editor is imported, so that no request can leave the test.
const actualApi = { ...(await import("../features/mentions/api")) };
mock.module("../features/mentions/api", () => ({
  ...actualApi,
  listMentionTargets: (organizationId: string, params: MentionTargetParams) => {
    requests.push({ organizationId, ...params });
    return answer(params);
  },
  resolveMentions: async () => ({ success: true, data: [] }),
}));
const { ApiError } = await import("../api/axios");
const { MarkdownEditor } = await import("./markdown-editor");
const { MENTION_TRIGGER_TYPES } = await import("./markdown-editor-mention-suggestions");
const { Dialog, DialogContent, DialogTitle } = await import("@oba/ui/components/dialog");

const actGlobal = globalThis as { IS_REACT_ACT_ENVIRONMENT?: boolean };
const previousActEnvironment = actGlobal.IS_REACT_ACT_ENVIRONMENT;
const cleanups: (() => Promise<void>)[] = [];
/** Every value the mounted editor reported through `onChange`. */
const saved: string[] = [];
let editor: Editor;

beforeAll(() => {
  actGlobal.IS_REACT_ACT_ENVIRONMENT = true;
  setBrowserRuntimeConfig(readRuntimeConfig());
});

beforeEach(() => {
  requests.length = 0;
  saved.length = 0;
  answer = rows();
});

afterEach(async () => {
  for (const cleanup of cleanups.splice(0)) await cleanup();
});

afterAll(async () => {
  mock.module("../features/mentions/api", () => actualApi);
  actGlobal.IS_REACT_ACT_ENVIRONMENT = previousActEnvironment;
  await GlobalRegistrator.unregister();
});

const id = (n: number) => `0a1b2c3d-1111-2222-3333-44445555666${n}`;
const row = (type: string, n: number, label = `${type}-${n}`): MentionTarget => ({
  type,
  id: id(n),
  label,
  app: null,
  path: "",
});
const rows =
  (...data: MentionTarget[]): Answer =>
  async () => ({ success: true, data });
const failure =
  (error: Error): Answer =>
  () =>
    Promise.reject(error);

interface EditorProps {
  value?: string;
  mentions?: boolean;
  disabled?: boolean;
  readOnly?: boolean;
}

/** Mounts the component users write in. Only an editor with mentions gets providers. */
async function mount(first: EditorProps = {}, { dialog = false, organization = true } = {}) {
  const container = document.body.appendChild(document.createElement("div"));
  const root = createRoot(container);
  const client = makeQueryClient();
  const initial = { mentions: true, value: "", ...first };
  let update: (next: EditorProps) => void = () => undefined;
  let isDialogOpen = true;

  function Harness() {
    const [props, setProps] = useState(initial);
    const [open, setOpen] = useState(true);
    isDialogOpen = open;
    update = (next) => setProps((current) => ({ ...current, ...next }));
    const field = (
      <MarkdownEditor
        {...props}
        onChange={(value: string) => {
          saved.push(value);
          update({ value });
        }}
      />
    );
    if (!dialog) return field;
    return (
      <Dialog open={open} onOpenChange={setOpen}>
        <DialogContent aria-describedby={undefined}>
          <DialogTitle>Ticket</DialogTitle>
          {field}
        </DialogContent>
      </Dialog>
    );
  }

  const user = { defaultOrganizationId: organization ? "org-a" : null };
  const session = { user, expires: "" } as unknown as Session;
  await act(async () =>
    root.render(
      <NextIntlClientProvider locale={Locale.EN} messages={en} timeZone="UTC">
        {initial.mentions ? (
          <SessionProvider session={session} refetchOnWindowFocus={false}>
            <QueryClientProvider client={client}>
              <Harness />
            </QueryClientProvider>
          </SessionProvider>
        ) : (
          <Harness />
        )}
      </NextIntlClientProvider>
    )
  );
  cleanups.push(async () => {
    await act(async () => root.unmount());
    client.clear();
    container.remove();
  });
  await wait();
  const mounted = document.querySelector<HTMLElement & { editor?: Editor }>(".ProseMirror");
  if (!mounted?.editor) throw new Error("The Markdown editor did not mount");
  editor = mounted.editor;
  return {
    set: async (next: EditorProps) => {
      await act(async () => update(next));
      await wait();
    },
    isDialogOpen: () => isDialogOpen,
  };
}

/** Mounts and puts the focus in the editor, as for someone who is about to write. */
async function write(...args: Parameters<typeof mount>) {
  const mounted = await mount(...args);
  await act(async () => editor.view.dom.focus());
  return mounted;
}

const wait = (ms = 20) =>
  act(async () => {
    await new Promise((resolve) => setTimeout(resolve, ms));
  });
/** Past the debounce of the search, then once more for the answer to be drawn. */
const settle = async () => {
  await wait(330);
  await wait();
};
const insert = (text: string) => {
  for (const char of text) editor.view.dispatch(editor.state.tr.insertText(char));
};
const type = (text: string) => act(async () => insert(text));
const run = (command: () => unknown) =>
  act(async () => {
    command();
  });
const caretTo = (position: number) => run(() => editor.commands.setTextSelection(position));
/** False when the key was taken by the list or the editor. */
const press = (key: string, init: KeyboardEventInit = {}) =>
  editor.view.dom.dispatchEvent(
    new KeyboardEvent("keydown", { key, bubbles: true, cancelable: true, ...init })
  );
const key = (name: string, init?: KeyboardEventInit) => run(() => press(name, init));
const click = (element: HTMLElement) => run(() => element.click());

const { users, items } = en.mentions.suggestions;
const list = () =>
  document.querySelector<HTMLElement>(
    `[role="dialog"][aria-label="${users}"], [role="dialog"][aria-label="${items}"]`
  );
const options = () => [...document.querySelectorAll<HTMLElement>('[role="option"]')];
const labels = () => options().map((option) => option.textContent);
const activeLabels = () =>
  options()
    .filter((option) => option.getAttribute("aria-selected") === "true")
    .map((option) => option.textContent);
const status = () => document.querySelector('[role="status"]')?.textContent;
const alert = () => document.querySelector('[role="alert"]');
const retryButton = () => alert()?.querySelector("button") ?? null;
const referenced = (attribute: string) =>
  document.getElementById(editor.view.dom.getAttribute(attribute) ?? "");
const paragraphs = () => editor.state.doc.childCount;
const chips = () =>
  ((editor.getJSON() as JSONContent).content ?? [])
    .flatMap((block) => block.content ?? [])
    .filter((node) => node.type === "entityMention")
    .map((node) => node.attrs);
const suggestionPlugins = () =>
  editor.state.plugins.filter((plugin) =>
    /suggestion/i.test((plugin as unknown as { key: string }).key)
  );

test.each([
  ["@", users, ["USER"], 10],
  ["#", items, ["COMPLIANCE_POLICY", "DOCUMENT", "KALKAN_PAGE", "RELATION", "TICKET"], 5],
])("%s searches its own types only", async (trigger, name, types, amount) => {
  await write();
  await type(`${trigger}ab`);
  await settle();
  // A type added to the schema has to be placed in one of the two lists.
  const everyType = Object.values(MENTION_TRIGGER_TYPES).flat().sort();
  expect(everyType).toEqual([...MentionEntityTypeSchema.options].sort());
  expect(list()?.getAttribute("aria-label")).toBe(name);
  expect(requests).toEqual([
    { organizationId: "org-a", search: "ab", types, amount },
  ] as typeof requests);
});

test.each([
  ["@", ["USER-1"]],
  ["#", ["TICKET-2"]],
])("%s drops rows of other types and rows without a usable id", async (trigger, shown) => {
  answer = rows(row("USER", 1), row("TICKET", 2), row("GADGET", 3), {
    ...row(trigger === "@" ? "USER" : "TICKET", 4),
    id: "not-an-id",
  });
  await write();
  await type(`${trigger}ab`);
  await settle();
  expect(labels()).toEqual(shown);
});

test.each([
  ["@", "USER", `<@${id(1)}>`],
  ["#", "TICKET", `<#ticket:${id(1)}>`],
  ["#", "COMPLIANCE_POLICY", `<#compliance_policy:${id(1)}>`],
  ["#", "RELATION", `<#relation:${id(1)}>`],
  ["#", "DOCUMENT", `<#document:${id(1)}>`],
  ["#", "KALKAN_PAGE", `<#kalkan_page:${id(1)}>`],
])("%s picks a %s as its token and one space", async (trigger, kind, token) => {
  answer = rows(row(kind, 1));
  await write();
  await type(`see ${trigger}ab`);
  await settle();
  await key("Enter");
  expect(saved.at(-1)).toBe(`see ${token} `);
  expect(chips()).toHaveLength(1);
  expect(paragraphs()).toBe(1);
  expect(list()).toBeNull();
});

test("a space that already follows the pick is not doubled", async () => {
  answer = rows(row("USER", 1));
  await write();
  await type(" tail");
  await caretTo(1);
  await type("@ab");
  await settle();
  await key("Enter");
  expect(saved.at(-1)).toBe(`<@${id(1)}> tail`);
});

test("a label is shown as text and never enters the document", async () => {
  const label = "<img src=x onerror=alert(1)>";
  answer = rows(row("USER", 1, label));
  await write();
  await type("@ab");
  await settle();
  expect(labels()).toEqual([label]);
  expect(document.querySelector("img")).toBeNull();

  await click(options()[0]!);
  await wait();
  expect(chips()).toEqual([expect.objectContaining({ id: id(1), label: null })]);
  const written = [JSON.stringify(editor.getJSON()), editor.getHTML(), saved.at(-1)];
  for (const output of written) expect(output).not.toContain("onerror");
});

test("a failed search logs neither the error nor its token", async () => {
  const error = new ApiError("search failed", {
    status: 500,
    cause: { config: { headers: { Authorization: "Bearer SECRET-TOKEN" } } },
  });
  answer = failure(error);
  const methods = Object.keys(console).filter(
    (name) => typeof console[name as keyof Console] === "function"
  ) as "error"[];
  expect(methods).toEqual(expect.arrayContaining(["log", "error", "warn", "info", "debug"]));
  const spies = methods.map((name) => spyOn(console, name).mockImplementation(() => undefined));
  try {
    await write();
    await type("@ab");
    await settle();
    expect(alert()?.textContent).toContain(en.mentions.suggestions.error);
    await click(retryButton()!);
    await wait();
    expect(requests).toHaveLength(2);

    const logged = spies.flatMap((spy) => spy.mock.calls).flat() as unknown[];
    expect(logged.includes(error)).toBe(false);
    const text = logged.map((value) => Bun.inspect(value, { depth: 10 })).join("\n");
    expect(text).not.toContain("SECRET-TOKEN");
    expect(text).not.toContain("search failed");
  } finally {
    for (const spy of spies) spy.mockRestore();
  }
});

test.each(["@", "#"])(
  "%s shows a hint, then loading, then that nothing matches",
  async (trigger) => {
    await write();
    for (const text of [trigger, "a"]) {
      await type(text);
      await settle();
      expect(list()?.textContent).toBe(en.mentions.suggestions.hint);
    }
    expect(requests).toEqual([]);
    await type("b");
    expect(status()).toBe(en.mentions.loading);
    await settle();
    expect(status()).toBe(en.noResults);
  }
);

test("retry asks again and shows the rows", async () => {
  answer = failure(new ApiError("down", { status: 500 }));
  await write();
  await type("@ab");
  await settle();
  expect(alert()?.textContent).toBe(en.mentions.suggestions.error + en.mentions.retry);

  answer = rows(row("USER", 1));
  await click(retryButton()!);
  await wait();
  expect(requests).toHaveLength(2);
  expect(activeLabels()).toEqual(["USER-1"]);
});

test.each([
  ["a 401", 401, true, 1],
  ["a 403", 403, true, 1],
  ["no organization", 500, false, 0],
])("%s gives an error without retry", async (_name, code, organization, sent) => {
  answer = failure(new ApiError("refused", { status: code }));
  await write({}, { organization });
  await type("@ab");
  await settle();
  expect(alert()?.textContent).toBe(en.mentions.suggestions.error);
  expect(retryButton()).toBeNull();
  expect(requests).toHaveLength(sent);
});

const toggleCode = () => editor.commands.toggleCode();
const setCodeBlock = () => editor.commands.setCodeBlock();

test.each<[string, string, (string | (() => unknown))[]]>([
  ["an e-mail address", "name@oba.nl", ["name@oba.nl"]],
  ["a # inside a word", "a#bc", ["a#bc"]],
  ["a code block", "```json\n@ab\n```", [setCodeBlock, "@ab"]],
  ["inline code", "`see @ab`", [toggleCode, "see @ab"]],
  ["inline code right after plain text", "see `@ab`", ["see ", toggleCode, "@ab"]],
])("nothing opens in %s", async (_name, markdown, steps) => {
  await write();
  for (const step of steps) await (typeof step === "string" ? type(step) : run(step));
  await settle();
  expect(saved.at(-1)).toBe(markdown);
  expect(list()).toBeNull();
  expect(requests).toEqual([]);
});

test("the arrows move the active row, the editor names it and Enter picks it", async () => {
  answer = rows(row("USER", 1), row("USER", 2), row("USER", 3));
  await write();
  await type("@ab");
  await settle();
  const moves: [string, string][] = [
    ["ArrowDown", "USER-2"],
    ["ArrowDown", "USER-3"],
    ["ArrowUp", "USER-2"],
  ];
  expect(referenced("aria-activedescendant")?.textContent).toBe("USER-1");
  for (const [arrow, label] of moves) {
    await key(arrow);
    expect(activeLabels()).toEqual([label]);
    expect(referenced("aria-activedescendant")?.textContent).toBe(label);
  }
  expect(referenced("aria-controls")?.getAttribute("role")).toBe("listbox");

  await key("Enter");
  expect(saved.at(-1)).toBe(`<@${id(2)}> `);
  expect(list()).toBeNull();
  expect(editor.view.dom.getAttribute("aria-controls")).toBeNull();
  expect(editor.view.dom.getAttribute("aria-activedescendant")).toBeNull();
});

test.each([
  ["Shift+Enter", "Enter", { shiftKey: true }],
  ["Tab", "Tab", {}],
])("%s picks nothing", async (_name, name, init) => {
  answer = rows(row("USER", 1));
  await write();
  await type("@ab");
  await settle();
  expect(options()).toHaveLength(1);
  await key(name, init);
  expect(chips()).toEqual([]);
});

test.each([
  ["hint", "@a", rows()],
  ["empty (every row dropped)", "@ab", rows(row("TICKET", 1))],
  ["error", "@ab", failure(new ApiError("down", { status: 500 }))],
])("Enter makes a new line in the %s state", async (_state, text, response) => {
  answer = response;
  await write();
  await type(text);
  await settle();
  expect(list()).not.toBeNull();
  await key("Enter");
  expect(paragraphs()).toBe(2);
  expect(chips()).toEqual([]);
});

test.each([
  [
    "right after the character is drawn",
    async () => {
      await type("c");
      await key("Enter");
    },
  ],
  [
    "before the character is drawn",
    () =>
      act(async () => {
        insert("c");
        press("Enter");
      }),
  ],
])("Enter %s picks no row of the older text", async (_name, typeAndEnter) => {
  answer = async ({ search }) => ({
    success: true,
    data: search === "ab" ? [row("USER", 1), row("USER", 2)] : [row("USER", 3), row("USER", 4)],
  });
  await write();
  await type("@ab");
  await settle();
  await key("ArrowDown");
  expect(activeLabels()).toEqual(["USER-2"]);

  await typeAndEnter();
  expect(chips()).toEqual([]);
  expect(paragraphs()).toBe(1);
  expect(editor.getText()).toBe("@abc");

  await settle();
  expect(activeLabels()).toEqual(["USER-3"]);
  await key("Enter");
  expect(saved.at(-1)).toBe(`<@${id(3)}> `);
});

test.each([false, true])(
  "Escape closes only the list and keeps the text (in a dialog: %p)",
  async (dialog) => {
    answer = rows(row("USER", 1));
    const { isDialogOpen } = await write({}, { dialog });
    await type("@ab");
    await settle();
    expect(options()).toHaveLength(1);
    await key("Escape");
    expect(list()).toBeNull();
    expect(isDialogOpen()).toBe(true);
    expect(editor.getText()).toBe("@ab");
    if (!dialog) return;
    // With the list closed, the next Escape is the dialog's.
    await key("Escape");
    expect(isDialogOpen()).toBe(false);
  }
);

test("a click picks a row and the editor keeps the focus", async () => {
  answer = rows(row("USER", 1), row("USER", 2));
  await write();
  await type("@ab");
  await settle();
  const mouseDown = new MouseEvent("mousedown", { bubbles: true, cancelable: true });
  await run(() => options()[1]!.dispatchEvent(mouseDown));
  expect(mouseDown.defaultPrevented).toBe(true);
  await click(options()[1]!);
  await wait();
  expect(saved.at(-1)).toBe(`<@${id(2)}> `);
  expect(document.activeElement).toBe(editor.view.dom);
});

test("a caret that jumps from # to @ leaves the @ list open", async () => {
  answer = async ({ types }) => ({
    success: true,
    data: [types?.[0] === "USER" ? row("USER", 1) : row("TICKET", 2)],
  });
  await write();
  await type("#ab @cd");
  await caretTo(4);
  await settle();
  expect(list()?.getAttribute("aria-label")).toBe(items);
  await caretTo(8);
  await settle();
  expect(list()?.getAttribute("aria-label")).toBe(users);
  expect(activeLabels()).toEqual(["USER-1"]);
});

const LOCKS: EditorProps[] = [{ disabled: true }, { readOnly: true }];

test.each(LOCKS)("an editor that is %o opens no list", async (locked) => {
  await write({ ...locked, value: "see @ab" });
  await caretTo(editor.state.doc.content.size - 1);
  await settle();
  expect(list()).toBeNull();
  expect(requests).toEqual([]);
});

test.each(LOCKS)("an open list goes away when the editor becomes %o", async (locked) => {
  answer = rows(row("USER", 1));
  const { set } = await write();
  await type("@ab");
  await settle();
  expect(options()).toHaveLength(1);
  await set(locked);
  expect(list()).toBeNull();
  expect(editor.view.dom.getAttribute("aria-activedescendant")).toBeNull();
  await key("Enter");
  expect(chips()).toEqual([]);
});

test("without mentions there is no suggestion, plugin or provider", async () => {
  await write({ mentions: false }, {});
  expect(suggestionPlugins()).toHaveLength(0);
  await type("@ab #cd");
  await settle();
  expect(saved.at(-1)).toBe("@ab #cd");
  expect(list()).toBeNull();
  expect(requests).toEqual([]);
});

const focusDom = () => editor.view.dom.focus();

test.each([
  ["that then gets the focus", mount, "see @ab", focusDom],
  ["that a command then focuses", mount, "see @ab", () => editor.commands.focus()],
  ["that has the focus", write, "see @ab", focusDom],
  ["that has the focus and adds a line below it", write, "# see @ab", focusDom],
])("a text loaded into an editor %s searches only after typing", async (_, start, value, focus) => {
  const { set } = await start();
  expect(suggestionPlugins()).toHaveLength(2);
  await set({ value });
  for (const isFocused of [start === write, true]) {
    if (isFocused) await run(focus);
    await settle();
    expect(editor.getText().trim()).toBe("see @ab");
    // The caret is behind the name, where a suggestion would match it.
    expect(editor.state.selection.from).toBe("see @ab".length + 1);
    expect(editor.isFocused).toBe(isFocused);
    expect(list()).toBeNull();
    expect(requests).toEqual([]);
  }
  await type("c");
  // A change of neither text nor caret leaves the open list alone.
  await run(() => editor.commands.scrollIntoView());
  await settle();
  expect(list()).not.toBeNull();
  expect(requests.map(({ search }) => search)).toEqual(["abc"]);
});
