import { afterAll, afterEach, beforeEach, describe, expect, mock, test } from "bun:test";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { NextIntlClientProvider } from "next-intl";
import type { ReactNode } from "react";
import { cleanup, renderLive, type Screen } from "@oba/shared/testing/live-render";
import en from "@/locales/en.json";
import { ChatDirectKind, type ChatMessageResponse } from "../../schemas";

// The server, the messages and the thread are stand-ins; the conversation that joins them is real.
let mobile: boolean;
const conversation = { id: "c-1", kind: ChatDirectKind.GROUP, name: "Release crew", memberIds: ["u-1"], users: {} };
const root = { id: "m-root", thread: { threadId: "t-1" }, users: {} } as unknown as ChatMessageResponse;

const replaced: [string, Record<string, unknown>][] = [];
function replace(path: string, actual: Record<string, unknown>, stand: Record<string, unknown>) {
  replaced.push([path, { ...actual }]);
  mock.module(path, () => ({ ...actual, ...stand }));
}
const nothing = () => undefined;
const None = () => null;

replace("@oba/ui/hooks/use-mobile", await import("@oba/ui/hooks/use-mobile"), { useIsMobile: () => mobile });
replace("../../hooks/use-chat-direct", await import("../../hooks/use-chat-direct"), {
  useChatDirectConversation: () => ({ data: conversation, isPending: false, isError: false }),
  useChatDirectGone: () => false,
});
replace("../../hooks/use-chat-messages", await import("../../hooks/use-chat-messages"), {
  useChatMeId: () => "u-1",
  useChatOrganizationId: () => "o-1",
  useChatMembers: () => ({ data: [] }),
});
replace("../../hooks/use-chat-realtime", await import("../../hooks/use-chat-realtime"), {
  useChatRealtime: () => ({ channelNewMessageCount: 0, threadNewMessageCount: 0, clearNewMessageCount: nothing }),
});
replace("../../hooks/use-mark-read", await import("../../hooks/use-mark-read"), {
  useChatUnreadMarker: () => ({ marker: null, clearMarker: nothing }),
});
replace("../../hooks/use-typing-users", await import("../../hooks/use-typing-users"), {
  useTypingUsers: () => ({ onSignal: nothing, typingUserIds: () => [] }),
});
replace("../chat-composer", await import("../chat-composer"), { ChatComposer: None, useChatCanWrite: () => true });
replace("../chat-connection-banner", await import("../chat-connection-banner"), { ChatConnectionBanner: None });
replace("../chat-read-receipts", await import("../chat-read-receipts"), {
  ChatReadReceiptsProvider: ({ children }: { children: ReactNode }) => children,
});
replace("../chat-message-actions", await import("../chat-message-actions"), {
  ChatMessageActionsProvider: ({ children }: { children: ReactNode }) => children,
});
replace("../chat-reactions", await import("../chat-reactions"), { ChatReactions: None });
replace("../chat-thread-summary", await import("../chat-thread-summary"), {
  ChatThreadSummary: ({ thread, onOpen }: { thread: { threadId: string }; onOpen: (id: string) => void }) => (
    <button onClick={() => onOpen(thread.threadId)}>Open thread</button>
  ),
});
replace("../chat-message-list", await import("../chat-message-list"), {
  ChatMessageList: ({ jumpTo, renderFooter }: { jumpTo: string | null; renderFooter: (message: ChatMessageResponse) => ReactNode }) => (
    <>
      <output>{jumpTo ?? "newest"}</output>
      {renderFooter(root)}
    </>
  ),
});
replace("../chat-thread-panel", await import("../chat-thread-panel"), {
  ChatThreadColumn: ({ open, children }: { open: boolean; children: ReactNode }) => (open ? children : null),
  ChatThreadPanel: ({ onJumpToChannelMessage }: { onJumpToChannelMessage: (id: string) => void }) => (
    <button onClick={() => onJumpToChannelMessage("m-quoted")}>Quoted message</button>
  ),
});
afterAll(() => {
  for (const [path, actual] of replaced) mock.module(path, () => actual);
});
afterEach(cleanup);

const { ChatDirectConversation } = await import("./chat-direct-conversation");

async function openThread(): Promise<Screen> {
  const screen = await renderLive(
    <QueryClientProvider client={new QueryClient()}>
      <NextIntlClientProvider locale="en" messages={en} timeZone="UTC">
        <ChatDirectConversation channelId="c-1" onBack={null} onClose={nothing} />
      </NextIntlClientProvider>
    </QueryClientProvider>,
  );
  await screen.byText("Open thread")?.click();
  expect(screen.byText("Quoted message")).not.toBeNull();
  await screen.byText("Quoted message")?.click();
  return screen;
}

describe("ChatDirectConversation", () => {
  beforeEach(() => {
    mobile = false;
  });

  test("shows a message its thread quotes beside the open thread", async () => {
    const screen = await openThread();
    expect(screen.byTag("output")[0]?.text).toBe("m-quoted");
    expect(screen.byText("Quoted message")).not.toBeNull();
  });

  test("closes the thread first on a phone, where it covers the conversation", async () => {
    mobile = true;
    const screen = await openThread();
    expect(screen.byTag("output")[0]?.text).toBe("m-quoted");
    expect(screen.byText("Quoted message")).toBeNull();
  });
});
