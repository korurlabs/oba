import { useInfiniteQuery, useQuery } from "@tanstack/react-query";
import { useMemo } from "react";

import { useMe } from "@/hooks/queries/users";
import {
  getChatMessage,
  getChatThread,
  getChatUnread,
  listChannelLatestMessages,
  listChannelMessages,
  listChatChannels,
  listChatMembers,
  listChatPins,
  listChatSpaces,
  listChatThreads,
  listThreadMessages,
  searchChatMessages,
  searchChatTickets,
  type ChannelLatestMessage,
  type ChatSearchInput,
} from "@/hooks/queries/chatApi";
import {
  CHAT_MAX_PAGES,
  chatFirstPageParam,
  chatKeys,
  chatNewerPageParam,
  chatNewestFirstNextPageParam,
  chatOlderPageParam,
  chatThreadsNextPageParam,
  flattenChatMessages,
} from "@/hooks/queries/chatCache";
import { useChatOutbox } from "@/hooks/queries/chatOutbox";
import { keepPreviousWithin } from "@/hooks/queries/placeholder";
import { BADGE_REFETCH_MS } from "@/hooks/queries/tickets";
import { toApiError } from "@/lib/api";
import { chatOrganizationIds } from "@/lib/chatSurface";
import { useActiveOrganizationId } from "@/lib/organizationStore";
import {
  CHAT_SEARCH_MIN,
  type ChatChannelResponse,
  type ChatConversationUnreadResponse,
  type ChatMemberResponse,
  type ChatMessageCursor,
  type ChatMessagePage,
  type ChatMessageResponse,
  type ChatSpace,
  type ChatThreadPage,
  type ChatThreadResponse,
  type ChatThreadStatus,
  type ChatTicketSuggestion,
  type ChatUnread,
} from "@/lib/schemas/chat";

export { chatKeys };

/** The active organization; chat data is scoped by it. */
export function useChatOrganizationId(): string | null {
  return useActiveOrganizationId();
}

/** The signed-in user's Oba user ID, once the profile is loaded. */
export function useChatMeId(): string | undefined {
  return useMe(true).data?.id;
}

/**
 * `GET /chat/unread`: the reader's unread state. The tab badge reads
 * `total`; the channel list reads the per-channel counts. Realtime keeps it
 * current, and the interval covers a closed realtime session. Only the tab
 * bar, mounted for as long as the tabs show, passes `poll`: every reader that
 * polled ran its own timer and read the same counts again at its own moment.
 */
export function useChatUnread({ poll = false }: { poll?: boolean } = {}) {
  const orgId: string | null = useActiveOrganizationId();
  return useQuery<ChatUnread>({
    queryKey: chatKeys.unread(orgId ?? ""),
    queryFn: () =>
      getChatUnread().catch((error: unknown) => {
        // A badge that fails to load is left off, not toasted every minute.
        console.warn("[chat] unread counts failed", error instanceof Error ? error.message : error);
        throw error;
      }),
    enabled: !!orgId,
    refetchInterval: poll ? BADGE_REFETCH_MS : false,
  });
}

/** The unread entry of one channel, by channel ID. */
export function chatChannelUnreadById(
  unread: ChatUnread | undefined
): ReadonlyMap<string, ChatConversationUnreadResponse> {
  return new Map((unread?.channels ?? []).map((channel) => [channel.id, channel]));
}

/**
 * `GET /chat/channels`: every channel the reader sees, private ones
 * included. `enabled` false only reads what is cached.
 */
export function useChatChannels(enabled: boolean = true) {
  const orgId: string | null = useActiveOrganizationId();
  return useQuery<ChatChannelResponse[]>({
    queryKey: chatKeys.channels(orgId ?? ""),
    queryFn: listChatChannels,
    enabled: enabled && !!orgId,
  });
}

/**
 * True when the active organization grants Chat: spaces and direct messages
 * exist only there. A Kazan-only member sees Updates and Pull Requests.
 */
export function useChatGranted(): boolean {
  const orgId: string | null = useActiveOrganizationId();
  const me = useMe(true).data;
  return orgId !== null && chatOrganizationIds(me).includes(orgId);
}

/** `GET /chat/spaces`: the reader's spaces in the organization's order, with their groups. */
export function useChatSpaces() {
  const orgId: string | null = useActiveOrganizationId();
  const granted: boolean = useChatGranted();
  return useQuery<ChatSpace[]>({
    queryKey: chatKeys.spaces(orgId ?? ""),
    queryFn: listChatSpaces,
    enabled: granted && !!orgId,
  });
}

/**
 * `GET /chat/members`: the organization's active members, online
 * first. `enabled` false only reads what is cached.
 */
export function useChatMembers(enabled: boolean = true) {
  const orgId: string | null = useActiveOrganizationId();
  return useQuery<ChatMemberResponse[]>({
    queryKey: chatKeys.members(orgId ?? ""),
    queryFn: () => listChatMembers(),
    enabled: enabled && !!orgId,
  });
}

/**
 * Whether a user is online, for the dot on their avatar: true or false for an
 * active member of the organization, undefined for anyone else (a former
 * member, nobody) and while the members load, so no dot shows. Every avatar
 * reads the one cached member list, which PRESENCE signals keep current.
 */
export function useChatPresence(): (userId: string | null | undefined) => boolean | undefined {
  const { data: members } = useChatMembers();
  return useMemo(() => {
    const online = new Map<string, boolean>(
      (members ?? []).map((member) => [member.userId.toLowerCase(), member.online])
    );
    return (userId) => (userId ? online.get(userId.toLowerCase()) : undefined);
  }, [members]);
}

/**
 * `GET /chat/members?channelId&authorsOnly=true`: everyone who wrote
 * in the channel, preselected when a public channel is made private. Read
 * only while `enabled`, so the change sheet asks once it switches to private.
 */
export function useChatChannelAuthors(channelId: string | null, enabled: boolean) {
  const orgId: string | null = useActiveOrganizationId();
  return useQuery<ChatMemberResponse[]>({
    queryKey: chatKeys.channelAuthors(orgId ?? "", channelId ?? ""),
    queryFn: () => listChatMembers(channelId as string, true),
    enabled: enabled && !!orgId && !!channelId,
  });
}

/**
 * The members who can be mentioned in a channel: the organization's active
 * members in a public channel, only the channel's members in a private one,
 * because the server refuses a mention of anyone else. Every channel sends its
 * id, because the server marks each member's access by the channel's own app
 * (Kazan for a purpose channel such as Updates, Chat for a general one). Waits
 * for the channel, so it never offers someone the channel would refuse. Only
 * the composer's `@` list passes `includeAgents`, so a person can address an
 * agent in its thread; every other member list leaves agents out.
 */
export function useChatChannelMembers(
  channel: ChatChannelResponse | undefined,
  includeAgents: boolean = false
) {
  const orgId: string | null = useActiveOrganizationId();
  const channelId: string = channel?.id ?? "";
  return useQuery<ChatMemberResponse[]>({
    queryKey: chatKeys.channelMembers(orgId ?? "", channelId, includeAgents),
    queryFn: () => listChatMembers(channelId, false, includeAgents),
    enabled: !!orgId && !!channel,
  });
}

/** The query key of a conversation's messages: a thread's, or the channel's own. */
export function chatConversationKey(orgId: string, channelId: string, threadId: string | null) {
  return threadId ? chatKeys.thread(orgId, threadId) : chatKeys.channel(orgId, channelId);
}

/**
 * The messages of a channel, or with `threadId` of one of its threads,
 * oldest first, with the device's unconfirmed sends. Pages load in both
 * directions from the newest page; at most `CHAT_MAX_PAGES` stay loaded.
 */
export function useChatMessages(channelId: string | null, threadId: string | null = null) {
  const orgId: string | null = useActiveOrganizationId();
  const query = useInfiniteQuery({
    queryKey: chatConversationKey(orgId ?? "", channelId ?? "", threadId),
    queryFn: ({ pageParam }: { pageParam: ChatMessageCursor }) =>
      threadId
        ? listThreadMessages(threadId, pageParam)
        : listChannelMessages(channelId as string, pageParam),
    initialPageParam: chatFirstPageParam(),
    getPreviousPageParam: (firstPage: ChatMessagePage) => chatOlderPageParam(firstPage),
    getNextPageParam: (lastPage: ChatMessagePage) => chatNewerPageParam(lastPage),
    maxPages: CHAT_MAX_PAGES,
    enabled: !!orgId && !!channelId,
  });
  const outbox = useChatOutbox(orgId, channelId, threadId);
  const messages: ChatMessageResponse[] = useMemo(
    () => flattenChatMessages(query.data),
    [query.data]
  );
  const lastPage: ChatMessagePage | undefined = query.data?.pages[query.data.pages.length - 1];
  const atNewest: boolean = !!lastPage && !lastPage.hasNewer;
  return { ...query, messages, outbox, atNewest };
}

/** How long a channel preview counts as fresh; realtime refreshes it before then. */
const PREVIEW_STALE_MS = 60_000;

/** No previews: the map while they load or failed, and for an organization without channels. */
const NO_PREVIEWS: ReadonlyMap<string, ChatMessageResponse | null> = new Map();

/**
 * The newest message of each readable channel, for the channel list, in one
 * request for every channel. A channel the answer lists with no message maps
 * to null; one it does not list (not readable, or the previews still load) is
 * missing. Realtime refreshes it when a channel's unread state changes and on
 * every re-sync.
 */
export function useChatChannelPreviews(
  channels: readonly ChatChannelResponse[]
): ReadonlyMap<string, ChatMessageResponse | null> {
  const orgId: string | null = useActiveOrganizationId();
  const hasReadable: boolean = channels.some((channel) => channel.member);
  const { data } = useQuery<ReadonlyMap<string, ChatMessageResponse | null>>({
    queryKey: chatKeys.previewsAll(orgId ?? ""),
    queryFn: async () =>
      new Map(
        (await listChannelLatestMessages()).map(
          (entry: ChannelLatestMessage) => [entry.channelId, entry.message] as const
        )
      ),
    enabled: !!orgId && hasReadable,
    staleTime: PREVIEW_STALE_MS,
  });
  return data ?? NO_PREVIEWS;
}

/** How often a failed link preview is asked again before it shows its error. */
const CHAT_MESSAGE_PREVIEW_RETRIES = 2;

/**
 * `GET /chat/messages/{id}`: one message as the reader sees it, for
 * the preview of a link to it; every link to one message shares the request.
 * A message the reader cannot see (404, 403) is null, an answer cached like
 * a message, so it is neither retried nor toasted. Any other failure is the
 * query's error, which the preview shows.
 */
export function useChatMessage(messageId: string | null) {
  const orgId: string | null = useActiveOrganizationId();
  return useQuery<ChatMessageResponse | null>({
    queryKey: chatKeys.message(orgId ?? "", messageId ?? ""),
    queryFn: async (): Promise<ChatMessageResponse | null> => {
      try {
        return await getChatMessage(messageId as string, true);
      } catch (error) {
        const kind: string = toApiError(error).kind;
        if (kind === "not-found" || kind === "forbidden") return null;
        throw error;
      }
    },
    enabled: !!orgId && !!messageId,
    retry: CHAT_MESSAGE_PREVIEW_RETRIES,
  });
}

/** `GET /chat/threads/{id}`: one thread with its root message, members and the reader's rights. */
export function useChatThread(threadId: string | null) {
  const orgId: string | null = useActiveOrganizationId();
  return useQuery<ChatThreadResponse>({
    queryKey: chatKeys.threadDetail(orgId ?? "", threadId ?? ""),
    queryFn: () => getChatThread(threadId as string),
    enabled: !!orgId && !!threadId,
  });
}

/**
 * `GET /chat/threads`: the threads of a channel whose effective status
 * is `status`, most recent activity first, a keyset page at a time. Realtime
 * marks the lists stale on thread changes and new replies; a list behind
 * another screen (`subscribed` false) only refetches once it shows again.
 */
export function useChatThreads(
  channelId: string | null,
  status: ChatThreadStatus,
  subscribed: boolean = true
) {
  const orgId: string | null = useActiveOrganizationId();
  return useInfiniteQuery({
    queryKey: chatKeys.threads(orgId ?? "", channelId ?? "", status),
    queryFn: ({ pageParam }: { pageParam: string | undefined }): Promise<ChatThreadPage> =>
      listChatThreads(channelId as string, status, pageParam),
    initialPageParam: undefined as string | undefined,
    getNextPageParam: (lastPage: ChatThreadPage) => chatThreadsNextPageParam(lastPage),
    enabled: !!orgId && !!channelId,
    subscribed,
  });
}

/** Suggestions of one typed text stay this long; the composer asks again after it. */
const TICKET_SUGGESTIONS_STALE_MS = 30_000;

/**
 * The tickets the composer offers after `#`: the reader's boards searched by
 * key or title. `search` is the debounced text; null while no `#` is typed.
 */
export function useChatTicketSuggestions(search: string | null) {
  const orgId: string | null = useActiveOrganizationId();
  return useQuery<ChatTicketSuggestion[]>({
    queryKey: chatKeys.ticketSuggestions(orgId ?? "", search ?? ""),
    queryFn: () =>
      searchChatTickets(search ?? "").catch((error: unknown) => {
        // The suggestion list shows the failure with a retry.
        console.warn("[chat] ticket search failed", error instanceof Error ? error.message : error);
        throw error;
      }),
    enabled: !!orgId && search !== null,
    staleTime: TICKET_SUGGESTIONS_STALE_MS,
    placeholderData: keepPreviousWithin(chatKeys.all(orgId ?? "")),
  });
}

/**
 * `GET /chat/pins`: the pinned messages of a channel and its threads,
 * most recently pinned first. PIN_CHANGED signals of the channel refresh it.
 */
export function useChatPins(channelId: string | null) {
  const orgId: string | null = useActiveOrganizationId();
  return useInfiniteQuery({
    queryKey: chatKeys.pins(orgId ?? "", channelId ?? ""),
    queryFn: ({ pageParam }: { pageParam: string | undefined }) =>
      listChatPins(channelId as string, pageParam),
    initialPageParam: undefined as string | undefined,
    getNextPageParam: (lastPage: ChatMessagePage) => chatNewestFirstNextPageParam(lastPage),
    enabled: !!orgId && !!channelId,
  });
}

/**
 * `GET /chat/search`: messages matching the text, newest first, a
 * page at a time. Runs from `CHAT_SEARCH_MIN` characters; the caller
 * passes the debounced, trimmed text.
 */
export function useChatSearch(input: ChatSearchInput) {
  const orgId: string | null = useActiveOrganizationId();
  return useInfiniteQuery({
    queryKey: chatKeys.search(orgId ?? "", input.q, input.authorId, input.channelId),
    queryFn: ({ pageParam }: { pageParam: string | undefined }) =>
      searchChatMessages(input, pageParam),
    initialPageParam: undefined as string | undefined,
    getNextPageParam: (lastPage: ChatMessagePage) => chatNewestFirstNextPageParam(lastPage),
    enabled: !!orgId && input.q.length >= CHAT_SEARCH_MIN,
  });
}
