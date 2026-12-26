import { afterAll, afterEach, beforeEach, describe, expect, mock, test } from "bun:test";
import { QueryClient, QueryClientProvider, type QueryKey } from "@tanstack/react-query";
import { cleanup, renderLive } from "@oba/shared/testing/live-render";
import { CHAT_USER_DESTINATION, chatOrganizationDestination } from "../lib/chat-realtime";
import { CHAT_KEYS } from "./query-keys";

// The socket is replaced: the test sends the frames and the reconnect itself.
const ORG = "o-1";
let handlers: Map<string, (body: unknown) => void>;
let resync: () => void;

const actualSubscription = { ...(await import("@/features/realtime/hooks/use-realtime-subscription")) };
const actualResync = { ...(await import("@/features/realtime/hooks/use-realtime-resync")) };
const actualStatus = { ...(await import("@/features/realtime/hooks/use-realtime-status")) };
const actualMutations = { ...(await import("./use-chat-mutations")) };
const actualMessages = { ...(await import("./use-chat-messages")) };

mock.module("@/features/realtime/hooks/use-realtime-subscription", () => ({
  useRealtimeSubscription: (destination: string | null, handler: (body: unknown) => void) => {
    if (destination) handlers.set(destination, handler);
  },
}));
mock.module("@/features/realtime/hooks/use-realtime-resync", () => ({
  useRealtimeResync: (onResync: () => void) => {
    resync = onResync;
  },
}));
mock.module("@/features/realtime/hooks/use-realtime-status", () => ({
  useRealtimeStatus: () => ({ status: "connected", errorCode: null }),
}));
mock.module("./use-chat-mutations", () => ({ ...actualMutations, useChatOutboxResend: () => undefined }));
mock.module("./use-chat-messages", () => ({ ...actualMessages, useChatOrganizationId: () => ORG }));
afterAll(() => {
  mock.module("@/features/realtime/hooks/use-realtime-subscription", () => actualSubscription);
  mock.module("@/features/realtime/hooks/use-realtime-resync", () => actualResync);
  mock.module("@/features/realtime/hooks/use-realtime-status", () => actualStatus);
  mock.module("./use-chat-mutations", () => actualMutations);
  mock.module("./use-chat-messages", () => actualMessages);
});

const { useChatChannelListRealtime } = await import("./use-chat-realtime");

function Listener() {
  useChatChannelListRealtime();
  return null;
}

const spaceMembers = CHAT_KEYS.spaceMembers(ORG, "s-1");
const channelMembers = CHAT_KEYS.members(ORG, "c-1", false);
const pins = CHAT_KEYS.pins(ORG, "c-1");
let queryClient: QueryClient;
const outdated = (queryKey: QueryKey) => queryClient.getQueryState(queryKey)?.isInvalidated;

beforeEach(async () => {
  handlers = new Map();
  queryClient = new QueryClient();
  const keys = [CHAT_KEYS.spaces(ORG), CHAT_KEYS.channels(ORG), CHAT_KEYS.unread(ORG), spaceMembers, channelMembers, pins];
  for (const queryKey of keys) queryClient.setQueryData(queryKey, []);
  await renderLive(
    <QueryClientProvider client={queryClient}>
      <Listener />
    </QueryClientProvider>,
  );
});
afterEach(cleanup);

describe("useChatChannelListRealtime", () => {
  test("a changed space reloads the spaces, the channels, the counts and the member lists", () => {
    handlers.get(CHAT_USER_DESTINATION)?.({ type: "SPACE_CHANGED", spaceId: "s-1" });
    expect(outdated(CHAT_KEYS.spaces(ORG))).toBe(true);
    expect(outdated(CHAT_KEYS.channels(ORG))).toBe(true);
    expect(outdated(CHAT_KEYS.unread(ORG))).toBe(true);
    expect(outdated(spaceMembers)).toBe(true);
    expect(outdated(channelMembers)).toBe(true);
    expect(outdated(pins)).toBe(false);
  });

  test("a person who comes online or leaves changes in every member list, on every page", () => {
    const online = (queryKey: QueryKey) =>
      queryClient.getQueryData<{ userId: string; online: boolean }[]>(queryKey)?.map((member) => member.online);
    const people = [
      { userId: "u-1", online: false },
      { userId: "u-2", online: false },
    ];
    for (const queryKey of [spaceMembers, channelMembers]) queryClient.setQueryData(queryKey, people);
    const presence = handlers.get(chatOrganizationDestination(ORG));

    presence?.({ type: "PRESENCE", userId: "u-1", online: true });
    expect(online(spaceMembers)).toEqual([true, false]);
    expect(online(channelMembers)).toEqual([true, false]);

    presence?.({ type: "PRESENCE", userId: "u-1", online: false });
    expect(online(spaceMembers)).toEqual([false, false]);
  });

  test("a reconnect reloads the spaces, the channels, the counts and the member lists", () => {
    resync();
    expect(outdated(CHAT_KEYS.spaces(ORG))).toBe(true);
    expect(outdated(CHAT_KEYS.channels(ORG))).toBe(true);
    expect(outdated(CHAT_KEYS.unread(ORG))).toBe(true);
    expect(outdated(spaceMembers)).toBe(true);
    expect(outdated(channelMembers)).toBe(true);
    expect(outdated(pins)).toBe(false);
  });
});
