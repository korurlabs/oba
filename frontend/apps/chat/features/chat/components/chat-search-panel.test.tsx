import { afterAll, afterEach, beforeAll, beforeEach, describe, expect, mock, test } from "bun:test";
import { GlobalRegistrator } from "@happy-dom/global-registrator";
import { NextIntlClientProvider } from "next-intl";
import { act, useState } from "react";
import { createRoot, type Root } from "react-dom/client";
import en from "@/locales/en.json";
import type { ChatMessageResponse } from "../schemas";

// Focus needs a real document.
GlobalRegistrator.register();

// The URL is a state and the server's answer is given; the field, the results and their texts are real.
interface Answer {
  data?: { pages: { items: ChatMessageResponse[] }[] };
  isPending: boolean;
}
let answer: Answer;
let initialText: string | null;
let render: () => Promise<void>;

const actualParams = { ...(await import("../hooks/use-chat-params")) };
const actualMessages = { ...(await import("../hooks/use-chat-messages")) };
const actualChannels = { ...(await import("../hooks/use-chat-channels")) };
mock.module("../hooks/use-chat-params", () => ({
  ...actualParams,
  useChatParams: () => [{ q: initialText, author: null }, (next: { q: string | null }) => void (initialText = next.q)],
}));
mock.module("../hooks/use-chat-messages", () => ({
  ...actualMessages,
  useChatMembers: () => ({ data: [], isError: false }),
  useChatSearch: () => ({ ...answer, isError: false, error: null, isFetching: false, hasNextPage: false }),
}));
mock.module("../hooks/use-chat-channels", () => ({ ...actualChannels, useChatOpenChannelId: () => "c-open" }));

const { ChatSearchField, ChatSearchPanel, focusChatSearchResults } = await import("./chat-search-panel");
const { ChatSidePanel } = await import("./chat-side-panel");

const actGlobal = globalThis as { IS_REACT_ACT_ENVIRONMENT?: boolean };
const previousActEnvironment = actGlobal.IS_REACT_ACT_ENVIRONMENT;
let root: Root;

const found = {
  id: "m-1",
  content: "The release is out",
  createdAt: "2026-12-25T09:00:00Z",
  threadId: null,
  author: { userId: "u-1", firstName: "Can", lastName: "Demir", email: "can@example.com" },
  users: {},
  attachments: [],
  ticketRefs: [],
} as unknown as ChatMessageResponse;
const typed: boolean[] = [];

function Pane() {
  const [open, setOpen] = useState(true);
  return (
    <>
      <ChatSearchField
        onTyped={(hasText) => {
          typed.push(hasText);
          setOpen(hasText);
        }}
        onToResults={focusChatSearchResults}
      />
      {open && (
        <ChatSidePanel title="Search messages" onClose={() => setOpen(false)}>
          <ChatSearchPanel field={false} onJump={() => undefined} />
        </ChatSidePanel>
      )}
    </>
  );
}

beforeAll(() => {
  actGlobal.IS_REACT_ACT_ENVIRONMENT = true;
});
beforeEach(async () => {
  typed.length = 0;
  initialText = "release";
  answer = { data: { pages: [{ items: [found] }] }, isPending: false };
  root = createRoot(document.body.appendChild(document.createElement("div")));
  render = () =>
    act(async () =>
      root.render(
        <NextIntlClientProvider locale="en" messages={en} timeZone="UTC">
          <Pane />
        </NextIntlClientProvider>,
      ),
    );
});
afterEach(async () => {
  await act(async () => root.unmount());
  document.body.replaceChildren();
});
afterAll(async () => {
  mock.module("../hooks/use-chat-params", () => actualParams);
  mock.module("../hooks/use-chat-messages", () => actualMessages);
  mock.module("../hooks/use-chat-channels", () => actualChannels);
  actGlobal.IS_REACT_ACT_ENVIRONMENT = previousActEnvironment;
  await GlobalRegistrator.unregister();
});

const field = () => document.querySelector("input");
const panel = () => document.querySelector("aside");
const jump = () => panel()?.querySelector("li button") ?? null;
const hasFocus = (element: Element | null) => !!element && document.activeElement === element;
const status = () => panel()?.querySelector('[role="status"]')?.textContent;
const key = (name: string) =>
  act(async () => {
    field()?.focus();
    field()?.dispatchEvent(new KeyboardEvent("keydown", { key: name, bubbles: true, cancelable: true }));
  });

describe("the state of a search", () => {
  test("is told by one status that stays, from the hint to the results", async () => {
    initialText = "r";
    await render();
    const region = panel()?.querySelector('[role="status"]');
    expect(region?.textContent).toBe("Type at least 2 characters to search the channel and its threads.");
    initialText = "release";
    await render();
    expect(region?.textContent).toBe("1 message shown");
    expect(region?.isConnected).toBe(true);
  });
});

describe("ChatSearchField", () => {
  test("Enter and ArrowDown go to the first result", async () => {
    await render();
    for (const name of ["Enter", "ArrowDown"]) {
      await key(name);
      expect(hasFocus(jump())).toBe(true);
    }
  });

  test("goes to the first result once it is in", async () => {
    answer = { isPending: true };
    await render();
    await key("Enter");
    expect(hasFocus(panel())).toBe(true);
    answer = { data: { pages: [{ items: [found] }] }, isPending: false };
    await render();
    expect(hasFocus(jump())).toBe(true);
  });

  test("Escape clears the text and says so at once", async () => {
    await render();
    await key("Escape");
    await render();
    expect(field()?.value).toBe("");
    expect(initialText).toBeNull();
    expect(typed).toEqual([false]);
    expect(!!panel()).toBe(false);
  });

  test("a click brings back results that were closed while the text stayed", async () => {
    await render();
    await act(async () => panel()?.querySelector("button")?.click());
    expect(!!panel()).toBe(false);
    await act(async () => field()?.click());
    expect(typed).toEqual([true]);
    expect(!!panel()).toBe(true);
  });
});

describe("ChatSearchPanel", () => {
  test("tells a screen reader the state of the search", async () => {
    answer = { isPending: true };
    await render();
    expect(status()).toBe(en.chat.search.loading);
    answer = { data: { pages: [{ items: [] }] }, isPending: false };
    await render();
    expect(status()).toBe(en.chat.search.empty);
    answer = { data: { pages: [{ items: [found] }] }, isPending: false };
    await render();
    expect(status()).toBe("1 message shown");
  });
});
