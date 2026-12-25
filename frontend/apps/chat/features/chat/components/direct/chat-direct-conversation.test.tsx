import { afterAll, afterEach, beforeEach, describe, expect, mock, test } from "bun:test";
import type { ReactNode } from "react";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { NextIntlClientProvider } from "next-intl";
import { cleanup, renderLive, type Screen } from "@oba/shared/testing/live-render";
import en from "@/locales/en.json";

// The conversation, its live updates and the parts that draw messages are
// stand-ins; which message the list is asked to show, and when the thread
// closes, is real.
const paths = {
  mobile: "@oba/ui/hooks/use-mobile",
  direct: "../../hooks/use-chat-direct",
  display: "./use-direct-display",
  messages: "../../hooks/use-chat-messages",
  realtime: "../../hooks/use-chat-realtime",
  marker: "../../hooks/use-mark-read",
  typing: "../../hooks/use-typing-users",
  actions: "../chat-message-actions",
  composer: "../chat-composer",
  banner: "../chat-connection-banner",
  list: "../chat-message-list",
  receipts: "../chat-read-receipts",
  summary: "../chat-thread-summary",
  thread: "../chat-thread-panel",
};
const actual = {
  mobile: { ...(await import("@oba/ui/hooks/use-mobile")) },
  direct: { ...(await import("../../hooks/use-chat-direct")) },
  display: { ...(await import("./use-direct-display")) },
  messages: { ...(await import("../../hooks/use-chat-messages")) },
  realtime: { ...(await import("../../hooks/use-chat-realtime")) },
  marker: { ...(await import("../../hooks/use-mark-read")) },
  typing: { ...(await import("../../hooks/use-typing-users")) },
  actions: { ...(await import("../chat-message-actions")) },
  composer: { ...(await import("../chat-composer")) },
  banner: { ...(await import("../chat-connection-banner")) },
  list: { ...(await import("../chat-message-list")) },
  receipts: { ...(await import("../chat-read-receipts")) },
  summary: { ...(await import("../chat-thread-summary")) },
  thread: { ...(await import("../chat-thread-panel")) },
};

interface ListProps {
  jumpTo: string | null;
  onJumpConsumed: () => void;
  renderFooter: (message: unknown) => ReactNode;
}
let list: ListProps;
let mobile: boolean;
let quoteInThread: (messageId: string) => void;
const none = () => undefined;
const conversation = { id: "d-1", kind: "GROUP", memberIds: ["ada", "can"] };
const withThread = { thread: { threadId: "t-1" }, users: {}, deleted: true, systemEvent: null };

mock.module(paths.mobile, () => ({ ...actual.mobile, useIsMobile: () => mobile }));
mock.module(paths.direct, () => ({
  ...actual.direct,
  useChatDirectConversation: () => ({ data: conversation, isPending: false, isError: false, error: null }),
  useChatDirectGone: () => false,
}));
mock.module(paths.display, () => ({
  ...actual.display,
  useChatDirectDisplay: () => ({ title: () => "Drill crew", avatars: () => [] }),
}));
mock.module(paths.messages, () => ({
  ...actual.messages,
  useChatMeId: () => "ada",
  useChatOrganizationId: () => "org",
}));
mock.module(paths.realtime, () => ({
  ...actual.realtime,
  useChatRealtime: () => ({ channelNewMessageCount: 0, threadNewMessageCount: 0, clearNewMessageCount: none }),
}));
mock.module(paths.marker, () => ({
  ...actual.marker,
  useChatUnreadMarker: () => ({ marker: null, clearMarker: none }),
}));
mock.module(paths.typing, () => ({
  ...actual.typing,
  useTypingUsers: () => ({ onSignal: none, typingUserIds: () => [] }),
}));
mock.module(paths.actions, () => ({
  ...actual.actions,
  ChatMessageActionsProvider: ({ children }: { children: ReactNode }) => children,
}));
mock.module(paths.composer, () => ({ ...actual.composer, ChatComposer: () => null, useChatCanWrite: () => true }));
mock.module(paths.banner, () => ({ ...actual.banner, ChatConnectionBanner: () => null }));
mock.module(paths.receipts, () => ({
  ...actual.receipts,
  ChatReadReceiptsProvider: ({ children }: { children: ReactNode }) => children,
}));
mock.module(paths.list, () => ({
  ...actual.list,
  ChatMessageList: (props: ListProps) => {
    list = props;
    return <div>{props.renderFooter(withThread)}</div>;
  },
}));
mock.module(paths.summary, () => ({
  ...actual.summary,
  ChatThreadSummary: ({ thread, onOpen }: { thread: { threadId: string }; onOpen: (id: string) => void }) => (
    <button onClick={() => onOpen(thread.threadId)}>Open thread</button>
  ),
}));
mock.module(paths.thread, () => ({
  ...actual.thread,
  ChatThreadColumn: ({ open, children }: { open: boolean; children: ReactNode }) => (open ? children : null),
  ChatThreadPanel: (props: { onJumpToChannelMessage: (messageId: string) => void }) => {
    quoteInThread = props.onJumpToChannelMessage;
    return <aside />;
  },
}));
afterAll(() => {
  for (const key of Object.keys(paths) as (keyof typeof paths)[]) mock.module(paths[key], () => actual[key]);
});

let consumed: number;
beforeEach(() => {
  consumed = 0;
  mobile = false;
});
afterEach(cleanup);

const { ChatDirectConversation } = await import("./chat-direct-conversation");

const client = new QueryClient();
const page = (jumpTo: string | null) => (
  <QueryClientProvider client={client}>
    <NextIntlClientProvider locale="en" messages={en} timeZone="UTC">
      <ChatDirectConversation
        channelId="d-1"
        jumpTo={jumpTo}
        onJumpConsumed={() => (consumed += 1)}
        onClose={none}
      />
    </NextIntlClientProvider>
  </QueryClientProvider>
);
const openThread = (screen: Screen) => screen.byText("Open thread")?.click();
const threadShown = (screen: Screen) => screen.byTag("aside").length > 0;

describe("ChatDirectConversation", () => {
  test("shows a linked message once, and again when the same one is asked for again", async () => {
    const screen = await renderLive(page("m-1"));
    expect(list.jumpTo).toBe("m-1");

    await screen.act(() => list.onJumpConsumed());
    expect(consumed).toBe(1);
    expect(list.jumpTo).toBeNull();

    await screen.rerender(page(null));
    await screen.rerender(page("m-1"));
    expect(list.jumpTo).toBe("m-1");
  });

  test("a message to show closes the open thread; the link that is taken out of the address does not", async () => {
    const screen = await renderLive(page("m-1"));
    await openThread(screen);
    expect(threadShown(screen)).toBe(true);
    await screen.rerender(page(null));
    expect(threadShown(screen)).toBe(true);

    await screen.rerender(page("m-2"));
    expect(threadShown(screen)).toBe(false);
    expect(list.jumpTo).toBe("m-2");
  });

  test("a message that the thread quotes shows in the conversation, with the thread still open", async () => {
    const screen = await renderLive(page(null));
    await openThread(screen);
    await screen.act(() => quoteInThread("m-3"));
    expect(list.jumpTo).toBe("m-3");
    expect(threadShown(screen)).toBe(true);
  });

  test("on a phone, where the thread covers the conversation, the quoted message closes it", async () => {
    mobile = true;
    const screen = await renderLive(page(null));
    await openThread(screen);
    await screen.act(() => quoteInThread("m-3"));
    expect(list.jumpTo).toBe("m-3");
    expect(threadShown(screen)).toBe(false);
  });
});
