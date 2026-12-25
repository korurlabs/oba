import { cache } from "react";
import type { Metadata } from "next";
import { getTranslations } from "next-intl/server";
import { dehydrate, HydrationBoundary, type QueryClient } from "@tanstack/react-query";
import { makeQueryClient } from "@oba/shared/providers/query-client";
import { auth } from "@oba/shared/libs/auth";
import { prefetchMe } from "@oba/shared/features/users/api/prefetch-me";
import { USERS_KEYS, type usersApi } from "@oba/shared/features/users/hooks/use-get-me";
import type { UserPreferences } from "@oba/shared/features/users/schema";
import { isChatClosedOnServer } from "@/components/layout/chat-access-server";
import {
  getChatUnread,
  listChannelMessages,
  listChatChannels,
  listChatDirectConversations,
  listChatSpaces,
  requireChatData,
} from "../api";
import { CHAT_KEYS, chatFirstPageParam, chatNewerPageParam } from "../hooks/query-keys";
import { isChatServedChannel } from "../lib/chat-route";
import { CHAT_PAGE_SIZE, type ChatChannelResponse, type ChatDirectConversationResponse } from "../schemas";
import { VoiceStage } from "@/features/voice/components/voice-stage";
import { ChatView } from "./chat-view";
import { ChatDirectRoute } from "./direct/chat-direct-route";

/** Runs a prefetch request; a failure is logged and rethrown, so nothing is cached and the client fetches. */
async function logFailure<T>(what: string, request: () => Promise<T>): Promise<T> {
  try {
    return await request();
  } catch (error) {
    const message = error instanceof Error ? `${error.name}: ${error.message}` : String(error);
    console.error(`[chat-page] ${what} prefetch failed, the client will refetch:`, message);
    throw error;
  }
}

export interface ChatRouteData {
  /** The request's query client; the page that renders dehydrates it. */
  queryClient: QueryClient;
  /** The session's default organization, the organization every chat request goes to. */
  orgId: string | undefined;
  /**
   * The GENERAL channels the reader sees (the daily updates and pull requests
   * channels are Kazan's), or null when they are unknown: no session token
   * (the dashboard layout sends the user to sign in), no organization, an
   * organization that does not grant Chat, or a failed request. A page then resolves nothing on the server and the
   * client view, which fetches the list itself, decides.
   */
  channels: ChatChannelResponse[] | null;
  /** The reader's preferences, which hold their own channel order. */
  preferences: UserPreferences | null | undefined;
  /**
   * Chat requests can be made: the session holds an access token, and the
   * selected organization grants Chat (or the server could not tell).
   */
  canFetch: boolean;
}

/**
 * The current user ("me"), the channel list and the spaces of a chat request,
 * prefetched under the keys the client hooks use. Once per request: the page that
 * resolves its channel from the list and the `ChatRoutePage` it renders share
 * one query client and one set of requests. All are best-effort: TanStack
 * Query does not cache a failed query, so on a failure the client fetches it
 * itself.
 */
export const loadChatRoute = cache(async (): Promise<ChatRouteData> => {
  const queryClient = makeQueryClient();
  const session = await auth();
  const orgId = session?.user?.defaultOrganizationId || undefined;
  // Without a token the dashboard layout sends the user to sign in; without
  // Chat in the organization the no-access panel takes the place of the
  // chat. A request would only fail.
  if (!session?.accessToken || (await isChatClosedOnServer())) {
    return { queryClient, orgId, channels: null, preferences: undefined, canFetch: false };
  }

  await Promise.all([
    prefetchMe(queryClient, session.accessToken, "chat-page"),
    orgId
      ? queryClient.prefetchQuery({
          queryKey: CHAT_KEYS.channels(orgId),
          queryFn: () => logFailure("channels", async () => requireChatData(await listChatChannels())),
        })
      : undefined,
    orgId
      ? queryClient.prefetchQuery({
          queryKey: CHAT_KEYS.spaces(orgId),
          queryFn: () => logFailure("spaces", async () => requireChatData(await listChatSpaces())),
        })
      : undefined,
  ]);
  const cached = orgId ? queryClient.getQueryData<ChatChannelResponse[]>(CHAT_KEYS.channels(orgId)) : undefined;
  const channels = cached ? cached.filter(isChatServedChannel) : null;
  const me = queryClient.getQueryData<Awaited<ReturnType<typeof usersApi.getMe>>>(USERS_KEYS.me);
  return { queryClient, orgId, channels, preferences: me?.data?.userPreferences, canFetch: true };
});

/**
 * The title of a chat page: the name of the channel `match` picks when the
 * reader can read it, else the chat's title.
 */
export async function chatRouteMetadata(match: (channel: ChatChannelResponse) => boolean): Promise<Metadata> {
  const { channels } = await loadChatRoute();
  const channel = channels?.find((candidate) => candidate.member && match(candidate));
  if (channel) return { title: channel.name };
  const t = await getTranslations("chat.channel");
  return { title: t("title") };
}

/**
 * True when the id is one of the reader's direct messages or group chats.
 * False also when the list could not be loaded, which is logged.
 */
export async function isChatDirectConversation(channelId: string): Promise<boolean> {
  const { queryClient, orgId, canFetch } = await loadChatRoute();
  if (!canFetch || !orgId) return false;
  const queryKey = CHAT_KEYS.directList(orgId);
  await queryClient.prefetchQuery({
    queryKey,
    queryFn: () => logFailure("direct", async () => requireChatData(await listChatDirectConversations())),
  });
  const conversations = queryClient.getQueryData<ChatDirectConversationResponse[]>(queryKey);
  return conversations?.some((conversation) => conversation.id === channelId) ?? false;
}

/**
 * Adds to the prefetch of `loadChatRoute` the reader's unread counts (they
 * place the "New messages" divider) and the newest page of the open channel
 * or direct conversation, so it renders from the HTML; `direct` adds the
 * inbox, which holds the conversation itself. Every prefetch is best-effort,
 * as in `loadChatRoute`.
 */
async function loadConversation(channelId: string | undefined, direct: boolean): Promise<QueryClient> {
  const { queryClient, orgId, canFetch } = await loadChatRoute();
  if (!canFetch || !orgId) return queryClient;

  await Promise.all([
    queryClient.prefetchQuery({
      queryKey: CHAT_KEYS.unread(orgId),
      queryFn: () => logFailure("unread", async () => requireChatData(await getChatUnread())),
    }),
    direct
      ? queryClient.prefetchQuery({
          queryKey: CHAT_KEYS.directList(orgId),
          queryFn: () => logFailure("direct", async () => requireChatData(await listChatDirectConversations())),
        })
      : undefined,
    channelId
      ? queryClient.prefetchInfiniteQuery({
          queryKey: CHAT_KEYS.channel(orgId, channelId),
          queryFn: () =>
            logFailure("channel", async () =>
              requireChatData(await listChannelMessages({ channelId, limit: CHAT_PAGE_SIZE })),
            ),
          initialPageParam: chatFirstPageParam(),
          getNextPageParam: chatNewerPageParam,
        })
      : undefined,
  ]);
  return queryClient;
}

/**
 * A chat page: the chat view on the channel its URL names. `channelId` is
 * undefined when the page could not resolve the channel on the server; the
 * client view then picks it from the list it fetches.
 */
export async function ChatRoutePage({ channelId }: { channelId?: string }) {
  const queryClient = await loadConversation(channelId, false);
  return (
    <HydrationBoundary state={dehydrate(queryClient)}>
      <ChatView />
    </HydrationBoundary>
  );
}

/** The page of a direct message or group chat, prefetched as a channel's page is. */
export async function ChatDirectRoutePage({ channelId }: { channelId: string }) {
  const queryClient = await loadConversation(channelId, true);
  return (
    <HydrationBoundary state={dehydrate(queryClient)}>
      <ChatDirectRoute channelId={channelId} />
    </HydrationBoundary>
  );
}

/**
 * A voice channel's page: the stage of its call instead of the chat view, so
 * no message list or composer ever opens on a channel that holds no
 * messages. The channel list `loadChatRoute` prefetched goes along, so the
 * stage renders from the HTML.
 */
export async function ChatVoiceRoutePage({ channelId }: { channelId: string }) {
  const { queryClient } = await loadChatRoute();
  return (
    <HydrationBoundary state={dehydrate(queryClient)}>
      <VoiceStage channelId={channelId} />
    </HydrationBoundary>
  );
}
