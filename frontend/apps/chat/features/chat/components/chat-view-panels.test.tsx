import { afterAll, afterEach, beforeAll, beforeEach, describe, expect, mock, test } from "bun:test";
import { GlobalRegistrator } from "@happy-dom/global-registrator";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { NextIntlClientProvider } from "next-intl";
import { act, useState, type ReactNode } from "react";
import { createRoot, type Root } from "react-dom/client";
import en from "@/locales/en.json";
import type { ChatMessageResponse } from "../schemas";

// Focus needs a real document.
GlobalRegistrator.register();

// The server, the URL and the messages are stand-ins; the header, the panels
// and the thread's column are real.
const channel = { id: "c-1", slug: "general", name: "general", topic: null, type: "TEXT", purpose: "GENERAL", member: true };
const none = () => undefined;
const nothing = () => null;
const children = (props: { children?: ReactNode }) => props.children;
const list = (items: unknown[], isPending = false) => ({
  data: isPending ? undefined : { pages: [{ items }] },
  isPending,
  isError: false,
  hasNextPage: false,
});
const person = { userId: "u-1", firstName: "Can", lastName: "Demir", email: "can@example.com" };
const pinned = {
  id: "m-1",
  content: "The release is out",
  createdAt: "2026-12-25T09:00:00Z",
  threadId: "t-1",
  author: person,
  users: {},
  attachments: [],
  ticketRefs: [],
} as unknown as ChatMessageResponse;
const thread = {
  id: "t-1",
  channelId: "c-1",
  title: "Drill prep",
  members: [person],
  messageCount: 2,
  lastMessageAt: "2026-12-25T09:00:00Z",
  rootMessage: {},
};
let threads: Record<string, ReturnType<typeof list>>;

const replaced: [string, Record<string, unknown>][] = [];
function replace(path: string, actual: Record<string, unknown>, standIn: Record<string, unknown>) {
  replaced.push([path, { ...actual }]);
  mock.module(path, () => ({ ...actual, ...standIn }));
}

replace("next/navigation", await import("next/navigation"), { useSearchParams: () => new URLSearchParams() });
replace("next-auth/react", await import("next-auth/react"), { useSession: () => ({ status: "authenticated" }) });
replace("@oba/shared/libs/i18n/navigation", await import("@oba/shared/libs/i18n/navigation"), {
  usePathname: () => "/chats/general",
  useRouter: () => ({ push: none, replace: none }),
});
replace("@oba/ui/hooks/use-mobile", await import("@oba/ui/hooks/use-mobile"), { useIsMobile: () => false });
replace("../hooks/use-chat-channels", await import("../hooks/use-chat-channels"), {
  useChatChannels: () => ({ data: [channel], isSuccess: true }),
  useChatOpenChannelId: () => "c-1",
});
replace("../hooks/use-chat-messages", await import("../hooks/use-chat-messages"), {
  useChatOrganizationId: () => "o-1",
  useChatMembers: () => ({ data: [] }),
  useChatPins: () => list([pinned]),
  useChatThreads: (_channelId: string, status: string) => threads[status],
});
replace("../hooks/use-chat-params", await import("../hooks/use-chat-params"), {
  useChatParams: () => {
    const [params, setParams] = useState<Record<string, string | null>>({ thread: null, jump: null, q: null });
    return [params, (next: Record<string, string | null>) => setParams((before) => ({ ...before, ...next }))];
  },
});
replace("../hooks/use-chat-realtime", await import("../hooks/use-chat-realtime"), {
  useChatRealtime: () => ({ channelNewMessageCount: 0, threadNewMessageCount: 0, clearNewMessageCount: none }),
});
replace("../hooks/use-chat-shortcuts", await import("../hooks/use-chat-shortcuts"), { useChatShortcuts: none });
replace("../hooks/use-mark-read", await import("../hooks/use-mark-read"), {
  useChatUnread: () => ({ data: undefined }),
  useChatUnreadMarker: () => ({ marker: null, clearMarker: none }),
});
replace("../hooks/use-typing-users", await import("../hooks/use-typing-users"), {
  useTypingUsers: () => ({ onSignal: none, typingUserIds: () => [] }),
});
replace("./chat-channel-dialog", await import("./chat-channel-dialog"), { useCanManageChatChannels: () => false });
replace("./chat-composer", await import("./chat-composer"), { ChatComposer: nothing, useChatCanWrite: () => true });
replace("./chat-connection-banner", await import("./chat-connection-banner"), { ChatConnectionBanner: nothing });
replace("./chat-message-actions", await import("./chat-message-actions"), { ChatMessageActionsProvider: children });
replace("./chat-message-list", await import("./chat-message-list"), { ChatMessageList: nothing });
replace("./chat-read-receipts", await import("./chat-read-receipts"), { ChatReadReceiptsProvider: children });
replace("./chat-thread-panel", await import("./chat-thread-panel"), { ChatThreadPanel: nothing });

const { ChatView } = await import("./chat-view");

const actGlobal = globalThis as { IS_REACT_ACT_ENVIRONMENT?: boolean };
const previousActEnvironment = actGlobal.IS_REACT_ACT_ENVIRONMENT;
let root: Root;
const show = () =>
  act(async () =>
    root.render(
      <QueryClientProvider client={new QueryClient()}>
        <NextIntlClientProvider locale="en" messages={en} timeZone="UTC">
          <ChatView />
        </NextIntlClientProvider>
      </QueryClientProvider>,
    ),
  );

beforeAll(() => {
  actGlobal.IS_REACT_ACT_ENVIRONMENT = true;
});
beforeEach(async () => {
  threads = { ACTIVE: list([thread]), CLOSED: list([], true), ARCHIVED: list([]) };
  root = createRoot(document.body.appendChild(document.createElement("div")));
  await show();
});
afterEach(async () => {
  await act(async () => root.unmount());
  document.body.replaceChildren();
});
afterAll(async () => {
  for (const [path, actual] of replaced) mock.module(path, () => actual);
  actGlobal.IS_REACT_ACT_ENVIRONMENT = previousActEnvironment;
  await GlobalRegistrator.unregister();
});

const panel = (label: string) => document.querySelector(`aside[aria-label="${label}"]`);
const status = () => document.querySelector('aside [role="status"]');
const press = (element: Element | null | undefined) =>
  act(async () => {
    if (!(element instanceof HTMLElement)) throw new Error("nothing to press");
    element.focus();
    // A tab changes on the press of the mouse, a button on the click.
    element.dispatchEvent(new MouseEvent("mousedown", { bubbles: true, button: 0 }));
    element.click();
  });
const headerButton = (label: string) => press(document.querySelector(`header button[aria-label="${label}"]`));

describe("a thread that is picked in a panel on a wide screen", () => {
  for (const [what, button, title] of [
    ["a thread", en.chat.thread.list.button, en.chat.thread.list.title],
    ["a pinned message of a thread", en.chat.pins.button, en.chat.pins.title],
  ] as const) {
    test(`takes the focus with the place of the panel: ${what}`, async () => {
      await headerButton(button);
      await press(panel(title)?.querySelector("li button"));
      expect(!!panel(title)).toBe(false);
      expect(document.activeElement === panel(en.chat.thread.panelLabel)).toBe(true);
    });
  }
});

describe("the state of a panel's list", () => {
  test("is told by one status that stays while the tab and its answer change", async () => {
    await headerButton(en.chat.thread.list.button);
    const region = status();
    expect(region?.textContent).toBe("1 thread shown");

    const tab = (name: string) => [...document.querySelectorAll('[role="tab"]')].find((item) => item.textContent === name);
    await press(tab(en.chat.thread.list.closed));
    expect(status()?.textContent).toBe(en.chat.thread.list.loading);
    await press(tab(en.chat.thread.list.archived));
    expect(status()?.textContent).toBe(en.chat.thread.list.emptyArchived);
    expect(status() === region).toBe(true);
  });

  test("tells how many pinned messages are shown", async () => {
    await headerButton(en.chat.pins.button);
    expect(status()?.textContent).toBe("1 pinned message shown");
  });
});
