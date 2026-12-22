import { afterAll, afterEach, beforeEach, describe, expect, mock, spyOn, test } from "bun:test";
import { QueryClientProvider, type QueryClient } from "@tanstack/react-query";
import { Editor, type JSONContent } from "@tiptap/core";
import { StarterKit } from "@tiptap/starter-kit";
import { useEditorState, type ReactNodeViewProps } from "@tiptap/react";
import type { Session } from "next-auth";
import { SessionContext } from "next-auth/react";
import { NextIntlClientProvider } from "next-intl";
import type { ReactElement } from "react";
import { renderToStaticMarkup } from "react-dom/server";

import { ApiError } from "../api/axios";
import type { MentionKey, MentionTarget } from "../features/mentions/schemas";
import { readRuntimeConfig, setBrowserRuntimeConfig } from "../lib/runtime-config";
import en from "../locales/en.json";
import { makeQueryClient } from "../providers/query-client";
import { cleanup, renderLive, type Handle, type Screen } from "../testing/live-render";
import { Locale } from "../types";
import { EntityMention } from "./markdown-editor-mention";

type Answer = { success: boolean; data: MentionTarget[] };

let sent: { organizationId: string; items: MentionKey[] }[];
let answer: (items: MentionKey[]) => Promise<Answer>;

// Mocked before the chip is imported, so that no request can leave the test.
const actualApi = { ...(await import("../features/mentions/api")) };
mock.module("../features/mentions/api", () => ({
  ...actualApi,
  resolveMentions: (organizationId: string, items: MentionKey[]) => {
    sent.push({ organizationId, items });
    return answer(items);
  },
}));
const { MentionChipNodeView, MentionTargetsProvider } =
  await import("./markdown-editor-mention-chip");

const RESTRICTED = "Restricted item";
/** The name the author picked, which no reader may see. */
const PICKED = "Secret";
const KAZAN = readRuntimeConfig().appUrls.kazan;
setBrowserRuntimeConfig(readRuntimeConfig());

let client: QueryClient;
let editor: Editor;

beforeEach(() => {
  client = makeQueryClient();
  sent = [];
  answer = resolveAll;
});
afterEach(async () => {
  await cleanup();
  client.clear();
  editor.destroy();
});
afterAll(() => {
  mock.module("../features/mentions/api", () => actualApi);
});

function idAt(index: number): string {
  return `00000000-0000-0000-0000-${String(index).padStart(12, "0")}`;
}

/** Every item asked for, with a label from its id unless `fields` replaces it. */
const answerWith =
  (fields: Partial<MentionTarget>) =>
  async (items: MentionKey[]): Promise<Answer> => {
    const row = { app: "KAZAN", path: "/t" };
    const label = (id: string) => `No ${Number(id.slice(-12))}`;
    const data = items.map((item) => ({ ...item, ...row, label: label(item.id), ...fields }));
    return { success: true, data };
  };
const resolveAll = answerWith({});
const resolveNone = async (): Promise<Answer> => ({ success: true, data: [] });
const neverAnswer = () => new Promise<Answer>(() => undefined);
/** As the API client fails: the cause holds the request with its bearer token. */
const failWith = (status?: number) => async (): Promise<Answer> => {
  const cause = { config: { headers: { Authorization: "Bearer token" } } };
  throw new ApiError("Refused", { status, code: "REFUSED", cause });
};

function chip(id: unknown, type: unknown = "ticket"): JSONContent {
  return { type: "entityMention", attrs: { type, id, label: PICKED } };
}

function textOf(...content: JSONContent[]): JSONContent {
  return { type: "doc", content: [{ type: "paragraph", content }] };
}

/** Draws the chips of the current document, as `EditorContent` does in the app. */
function Chips() {
  useEditorState({ editor, selector: ({ transactionNumber }) => transactionNumber });
  const nodes: ReactElement[] = [];
  editor.state.doc.descendants((node, position) => {
    if (node.type.name !== "entityMention") return;
    nodes.push(<MentionChipNodeView key={position} {...({ node } as ReactNodeViewProps)} />);
  });
  return nodes;
}

function tree(organizationId: string) {
  const data = { user: { defaultOrganizationId: organizationId }, expires: "" } as Session;
  return (
    <SessionContext.Provider value={{ data, status: "authenticated", update: async () => data }}>
      <QueryClientProvider client={client}>
        <NextIntlClientProvider locale={Locale.EN} messages={en} timeZone="UTC">
          <MentionTargetsProvider editor={editor}>
            <Chips />
          </MentionTargetsProvider>
        </NextIntlClientProvider>
      </QueryClientProvider>
    </SessionContext.Provider>
  );
}

/** A real editor without a view, which needs no DOM. */
async function show(...content: JSONContent[]): Promise<Screen> {
  const extensions = [StarterKit, EntityMention];
  editor = new Editor({ element: null, extensions, content: textOf(...content) });
  const screen = await renderLive(tree("org-a"));
  await screen.settle();
  return screen;
}

async function edit(screen: Screen, change: () => void): Promise<void> {
  await screen.act(change);
  await screen.settle();
}

/** The text of each chip, without the type name that only a screen reader says. */
function labels(screen: Screen): string[] {
  return screen
    .byAttribute("data-node-view-wrapper", "")
    .map((wrapper) => wrapper.text.replace(/^\w+\u00A0/, ""));
}

/** How many elements around the whole text of the only chip cancel a press. */
async function cancelledBy(screen: Screen, button: number): Promise<number> {
  const preventDefault = mock();
  const around = [...screen.byTag("span"), ...screen.byTag("a")].filter(
    (element: Handle) => element.text === screen.text()
  );
  for (const element of around) await element.click({ button, preventDefault });
  return preventDefault.mock.calls.length;
}

describe("a chip the member may read", () => {
  test.each<[string, string, Partial<MentionTarget>, string | null]>([
    ["an app and a path", "ticket", { path: "/tickets/1" }, `${KAZAN}/tickets/1`],
    ["a member", "user", { app: null, path: "" }, null],
    ["a member with an app and a path", "user", { path: "/tickets/1" }, null],
    ["no app", "ticket", { app: null }, null],
    ["an unknown app", "ticket", { app: "NEW_APP" }, null],
    ["an empty path", "ticket", { path: "" }, null],
    ["a path to another host", "ticket", { path: "//evil.test" }, null],
    ["a script as path", "ticket", { path: "javascript:alert(1)" }, null],
  ])("%s", async (_name, type, fields, href) => {
    answer = answerWith(fields);
    const screen = await show(chip(idAt(1), type));

    expect(screen.text()).toBe(`${type === "user" ? "Member" : "Ticket"}\u00A0No 1`);
    expect(screen.byAttribute("className", "sr-only")).toHaveLength(1);
    expect(screen.byTag("svg").map((icon) => icon.attribute("aria-hidden"))).toEqual(["true"]);
    const links = screen.byTag("a");
    expect(links.map((link) => link.attribute("href"))).toEqual(href === null ? [] : [href]);
    for (const link of links) {
      expect(link.attribute("rel")).toBe("noopener noreferrer");
      expect(link.attribute("target")).toBe("_blank");
    }
    // The main button gives `click`, the middle one `auxclick`.
    for (const button of [0, 1]) {
      expect(await cancelledBy(screen, button)).toBe(href === null ? 1 : 0);
    }
  });

  test("shows a label with HTML as text", async () => {
    const label = '<img src="x" onerror="alert(1)">';
    answer = answerWith({ label });
    const screen = await show(chip(idAt(1)));

    expect(screen.text()).toBe(`Ticket\u00A0${label}`);
    const html = renderToStaticMarkup(tree("org-a"));
    expect(html).toContain("&lt;img src=");
    expect(html).not.toContain("<img");
    expect(html).not.toContain(PICKED);
  });
});

describe("a chip without an answer", () => {
  test.each<[string, typeof answer, JSONContent, number]>([
    ["unresolved", resolveNone, chip(idAt(1)), 1],
    ["loading", neverAnswer, chip(idAt(1)), 1],
    ["failed with 500", failWith(500), chip(idAt(1)), 1],
    ["refused with 401", failWith(401), chip(idAt(1)), 1],
    ["refused with 403", failWith(403), chip(idAt(1)), 1],
    ["failed without a status", failWith(), chip(idAt(1)), 1],
    ["an answer for another type", answerWith({ type: "DOCUMENT" }), chip(idAt(1)), 1],
    ["an unknown type", resolveAll, chip(idAt(1), "constructor"), 0],
    ["a malformed id", resolveAll, chip("1"), 0],
  ])("%s logs nothing", async (_name, nextAnswer, content, requests) => {
    const methods = ["debug", "dir", "error", "info", "log", "table", "trace", "warn"] as const;
    const spies = methods.map((name) => spyOn(console, name));
    try {
      answer = nextAnswer;
      const screen = await show(content);

      expect(sent).toHaveLength(requests);
      expect(screen.text()).toBe(RESTRICTED);
      expect([...screen.byTag("a"), ...screen.byTag("svg")]).toEqual([]);
      expect(renderToStaticMarkup(tree("org-a"))).not.toContain(PICKED);
      for (const button of [0, 1]) expect(await cancelledBy(screen, button)).toBe(1);
      expect(spies.flatMap((spy) => spy.mock.calls)).toEqual([]);
    } finally {
      for (const spy of spies) spy.mockRestore();
    }
  });
});

describe("the limit of targets", () => {
  // Descending ids, so that the order of the document is not the sorted order.
  const ids = Array.from({ length: 501 }, (_, at) => idAt(501 - at));

  test("asks for the first 500 of 501 in 5 requests", async () => {
    const screen = await show(...ids.map((id) => chip(id)));

    expect(sent.map(({ items }) => items.length)).toEqual([100, 100, 100, 100, 100]);
    const asked = sent.flatMap(({ items }) => items.map(({ id }) => id));
    expect(asked.sort()).toEqual(ids.slice(0, 500).sort());
    expect(labels(screen).slice(-2)).toEqual(["No 2", RESTRICTED]);
    expect(screen.byTag("a")).toHaveLength(500);
  });

  test("counts a repeated target once", async () => {
    const repeated = [ids[0]!, ids[0]!, ...ids.slice(0, 500)];
    const screen = await show(...repeated.map((id) => chip(id)));

    expect(sent.map(({ items }) => items.length)).toEqual([100, 100, 100, 100, 100]);
    expect(labels(screen)).not.toContain(RESTRICTED);
  });
});

describe("the answers while the text or the reader changes", () => {
  const insert = (at: number, content: JSONContent) => () =>
    void editor.commands.insertContentAt(at, content);
  const addSecond = insert(2, chip(idAt(2)));
  const swapped = textOf(chip(idAt(2)), chip(idAt(1)));

  test("a known label stays while a new chip loads", async () => {
    const screen = await show(chip(idAt(1)));
    let release = () => undefined as void;
    answer = (items) =>
      new Promise((resolve) => (release = () => void resolveAll(items).then(resolve)));
    await edit(screen, addSecond);
    expect(labels(screen)).toEqual(["No 1", RESTRICTED]);

    await screen.act(() => release());
    await screen.settle();
    expect(labels(screen)).toEqual(["No 1", "No 2"]);
  });

  // A refusal may mean lost access, so it also outlives the chip that met it.
  test.each([
    [500, "No 1"],
    [401, RESTRICTED],
    [403, RESTRICTED],
  ])("no old label after a failure %p", async (status, afterRemoval) => {
    const screen = await show(chip(idAt(1)));
    expect(labels(screen)).toEqual(["No 1"]);
    answer = failWith(status);
    await edit(screen, addSecond);
    expect(labels(screen)).toEqual([RESTRICTED, RESTRICTED]);

    answer = neverAnswer;
    await edit(screen, () => void editor.commands.deleteRange({ from: 2, to: 3 }));
    expect(labels(screen)).toEqual([afterRemoval]);
  });

  test("no old label after the same chips fail to load again", async () => {
    const screen = await show(chip(idAt(1)));
    answer = failWith(500);
    await screen.act(() => client.invalidateQueries());
    await screen.settle();
    expect(sent).toHaveLength(2);
    expect(labels(screen)).toEqual([RESTRICTED]);
  });

  test("another organization never sees the earlier label", async () => {
    const screen = await show(chip(idAt(1)));
    expect(labels(screen)).toEqual(["No 1"]);
    answer = neverAnswer;
    await screen.rerender(tree("org-b"));
    expect(labels(screen)).toEqual([RESTRICTED]);
    expect(sent.map(({ organizationId }) => organizationId)).toEqual(["org-a", "org-b"]);
  });

  test.each<[string, () => void, string[]]>([
    ["typed text", insert(1, { type: "text", text: "a" }), ["No 1", "No 2"]],
    ["a repeated chip", insert(1, chip(idAt(2))), ["No 2", "No 1", "No 2"]],
    ["another order", () => void editor.commands.setContent(swapped), ["No 2", "No 1"]],
  ])("%s sends nothing", async (_name, change, expected) => {
    const screen = await show(chip(idAt(1)), chip(idAt(2)));
    const before = editor.state.doc;
    await edit(screen, change);
    expect(editor.state.doc.eq(before)).toBe(false);
    expect(labels(screen)).toEqual(expected);
    expect(sent).toHaveLength(1);
  });
});
