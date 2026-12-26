import { afterAll, afterEach, beforeEach, describe, expect, mock, test } from "bun:test";
import { act } from "react";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { NextIntlClientProvider } from "next-intl";
import { cleanup, renderLive } from "@oba/shared/testing/live-render";
import en from "@/locales/en.json";
import type { ChatChannelResponse } from "../schemas";

const ORG = "org-1";
const UPDATES = { id: "updates", slug: "updates", name: "Updates", purpose: "DAILY_UPDATES", type: "TEXT", member: true };
const GENERAL = { ...UPDATES, id: "general", slug: "general", name: "general", purpose: "GENERAL" };
const NOTICE = "You no longer have access to Updates.";

let visited: string[];
let notices: string[];
let listChannels: () => Promise<unknown>;
const router = { replace: (href: string) => void visited.push(href), push: (href: string) => void visited.push(href) };

// Copies, not the namespaces: mock.module rewrites a loaded module in place, so the
// afterAll restore would otherwise put the mocks back for the files that run later.
const actualNavigation = { ...(await import("@oba/shared/libs/i18n/navigation")) };
const actualAccess = { ...(await import("@/components/layout/use-kazan-access")) };
const actualMessages = { ...(await import("@/features/chat/hooks/use-chat-messages")) };
const actualApi = { ...(await import("@/features/chat/api")) };
const actualSonner = { ...(await import("sonner")) };
mock.module("@oba/shared/libs/i18n/navigation", () => ({
  ...actualNavigation,
  useRouter: () => router,
  usePathname: () => "/daily-updates",
}));
mock.module("@/components/layout/use-kazan-access", () => ({ ...actualAccess, useKazanOpen: () => true }));
mock.module("@/features/chat/hooks/use-chat-messages", () => ({ ...actualMessages, useChatOrganizationId: () => ORG }));
mock.module("@/features/chat/api", () => ({ ...actualApi, listChatChannels: () => listChannels() }));
mock.module("sonner", () => ({
  ...actualSonner,
  toast: { ...actualSonner.toast, info: (text: string) => void notices.push(text) },
}));
afterAll(() => {
  mock.module("@oba/shared/libs/i18n/navigation", () => actualNavigation);
  mock.module("@/components/layout/use-kazan-access", () => actualAccess);
  mock.module("@/features/chat/hooks/use-chat-messages", () => actualMessages);
  mock.module("@/features/chat/api", () => actualApi);
  mock.module("sonner", () => actualSonner);
});
afterEach(cleanup);

const { useOpenChannel } = await import("./chat-view");
const { CHAT_KEYS } = await import("../hooks/query-keys");

const answer = (...channels: object[]) => async () => ({ success: true, message: "ok", data: channels });

async function openUpdates() {
  let latest: ReturnType<typeof useOpenChannel> | undefined;
  function Probe() {
    latest = useOpenChannel(ORG);
    return null;
  }
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  await renderLive(
    <QueryClientProvider client={queryClient}>
      <NextIntlClientProvider locale="en" messages={en} timeZone="UTC">
        <Probe />
      </NextIntlClientProvider>
    </QueryClientProvider>,
  );
  const settle = () => act(async () => void (await new Promise((resolve) => setTimeout(resolve, 20))));
  await settle();
  return {
    channel: (): ChatChannelResponse | undefined => latest?.channel,
    /** What a CHANNEL_CHANGED signal and a reconnect do to the list. */
    refetchList: async () => {
      await act(async () => queryClient.invalidateQueries({ queryKey: CHAT_KEYS.channels(ORG) }));
      await settle();
    },
    /** What the message list does when the channel answers 404. */
    contentGone: async () => {
      await act(async () => latest?.onChannelLost("updates"));
      await settle();
    },
  };
}

beforeEach(() => {
  visited = [];
  notices = [];
  listChannels = answer(GENERAL, UPDATES);
});

/** Home only, so never a chat path, and one notice. */
function expectLeftOnce() {
  expect(new Set(visited)).toEqual(new Set(["/home"]));
  expect(notices).toEqual([NOTICE]);
}

describe("losing the open channel", () => {
  test("stays while the channel can be read", async () => {
    const view = await openUpdates();
    await view.refetchList();
    expect(view.channel()?.id).toBe("updates");
    expect([visited, notices]).toEqual([[], []]);
  });

  test("goes home and names the channel when the list answers without it first", async () => {
    const view = await openUpdates();
    listChannels = answer(GENERAL);
    await view.refetchList();
    expect(view.channel()).toBeUndefined();
    expectLeftOnce();
    await view.contentGone();
    expectLeftOnce();
  });

  test("goes home and names the channel when its messages answer 404 first", async () => {
    const view = await openUpdates();
    listChannels = answer(GENERAL);
    await view.contentGone();
    expectLeftOnce();
  });

  test("goes home when the reader is taken off a channel the list still shows", async () => {
    const view = await openUpdates();
    listChannels = answer(GENERAL, { ...UPDATES, member: false });
    await view.refetchList();
    expectLeftOnce();
  });

  test("goes home when the list cannot be loaded again", async () => {
    const view = await openUpdates();
    listChannels = async () => {
      throw new Error("unavailable");
    };
    await view.contentGone();
    expectLeftOnce();
  });

  test("goes home without a notice when no channel was open, so there is no name", async () => {
    listChannels = answer(GENERAL);
    const view = await openUpdates();
    await view.contentGone();
    expect(new Set(visited)).toEqual(new Set(["/home"]));
    expect(notices).toEqual([]);
  });
});
