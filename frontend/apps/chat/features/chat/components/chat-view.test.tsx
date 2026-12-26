import { afterAll, afterEach, beforeEach, describe, expect, mock, test } from "bun:test";
import type { ReactNode } from "react";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { NextIntlClientProvider } from "next-intl";
import { cleanup, renderLive } from "@oba/shared/testing/live-render";
import en from "@/locales/en.json";

// The server, the URL and the parts of the pane are stand-ins; what the view
// does when a thread asks for a message of the channel is real.
let mobile: boolean;
let changes: unknown[][];
let quoteInThread: (messageId: string) => void;
const channel = { id: "c-1", slug: "general", name: "general", topic: null, type: "TEXT", purpose: "GENERAL", member: true };
const none = () => undefined;
const nothing = () => null;
const children = (props: { children?: ReactNode }) => props.children;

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
replace("@oba/ui/hooks/use-mobile", await import("@oba/ui/hooks/use-mobile"), { useIsMobile: () => mobile });
replace("../hooks/use-chat-channels", await import("../hooks/use-chat-channels"), {
  useChatChannels: () => ({ data: [channel], isSuccess: true }),
});
replace("../hooks/use-chat-messages", await import("../hooks/use-chat-messages"), {
  useChatOrganizationId: () => "o-1",
});
replace("../hooks/use-chat-params", await import("../hooks/use-chat-params"), {
  useChatParams: () => [
    { thread: "t-1", jump: null, q: null, threadMessage: null },
    (...change: unknown[]) => changes.push(change),
  ],
});
replace("../hooks/use-chat-realtime", await import("../hooks/use-chat-realtime"), {
  useChatRealtime: () => ({ channelNewMessageCount: 0, threadNewMessageCount: 0, clearNewMessageCount: none }),
});
replace("../hooks/use-chat-shortcuts", await import("../hooks/use-chat-shortcuts"), { useChatShortcuts: none });
replace("../hooks/use-mark-read", await import("../hooks/use-mark-read"), {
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
replace("./chat-search-panel", await import("./chat-search-panel"), { ChatSearchField: nothing });
replace("./chat-threads-panel", await import("./chat-threads-panel"), { ChatThreadsButton: nothing });
replace("./chat-thread-panel", await import("./chat-thread-panel"), {
  ChatThreadColumn: children,
  ChatThreadPanel: (props: { onJumpToChannelMessage: (messageId: string) => void }) => {
    quoteInThread = props.onJumpToChannelMessage;
    return null;
  },
});
afterAll(() => {
  for (const [path, actual] of replaced) mock.module(path, () => actual);
});
beforeEach(() => {
  changes = [];
});
afterEach(cleanup);

const { ChatView } = await import("./chat-view");

async function quoteIn(isMobile: boolean) {
  mobile = isMobile;
  const screen = await renderLive(
    <QueryClientProvider client={new QueryClient()}>
      <NextIntlClientProvider locale="en" messages={en} timeZone="UTC">
        <ChatView />
      </NextIntlClientProvider>
    </QueryClientProvider>,
  );
  await screen.act(() => quoteInThread("m-1"));
}

describe("a message of the channel that the open thread quotes", () => {
  test("shows beside the open thread", async () => {
    await quoteIn(false);
    expect(changes).toEqual([[{ jump: "m-1" }]]);
  });

  test("closes the thread on a phone, where it covers the channel", async () => {
    await quoteIn(true);
    expect(changes).toEqual([[{ jump: "m-1", thread: null }, { history: "replace" }]]);
  });
});
