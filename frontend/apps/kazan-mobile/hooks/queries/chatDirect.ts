import { useMutation, useQuery, useQueryClient, type QueryClient } from "@tanstack/react-query";
import { useMemo } from "react";

import { chatDirectUnread, type ChatDirectUnread } from "@/components/chat/chatDirectModel";
import { toast } from "@/components/ui/toast";
import { useChatChannels, useChatUnread } from "@/hooks/queries/chat";
import {
  addChatGroupMembers,
  createChatGroup,
  deleteChatGroup,
  forwardChatMessage,
  getChatDirectConversation,
  leaveChatGroup,
  listChatDirectConversations,
  listChatMembers,
  openChatDirect,
  removeChatGroupMember,
  renameChatGroup,
  searchChatMessages,
} from "@/hooks/queries/chatApi";
import { chatKeys } from "@/hooks/queries/chatCache";
import { translate } from "@/i18n";
import { isApiError } from "@/lib/api";
import { useActiveOrganizationId } from "@/lib/organizationStore";
import {
  CHAT_ERROR_CODES,
  CHAT_SEARCH_MIN,
  type ChatDirectConversation,
  type ChatMemberResponse,
  type ChatMessageResponse,
} from "@/lib/schemas/chat";

function requireOrgId(orgId: string | null): string {
  if (!orgId) throw new Error("No active organization for the chat");
  return orgId;
}

/**
 * The text of a refused direct or group write: the app's own text for a
 * person without Chat access, whom the server names only as lacking "this
 * app", else the server's message in the reader's language.
 */
export function chatDirectErrorMessage(error: Error): string {
  if (isApiError(error, CHAT_ERROR_CODES.memberWithoutChatAccess)) {
    return translate("chatDirectErrorNoChatAccess");
  }
  return error.message.trim() !== "" ? error.message : translate("apiErrorGeneric");
}

/** A refused write is toasted; the requests are silent, so this is the only toast. */
function toastError(error: Error): void {
  console.warn("[chat-direct] write failed", error.message);
  toast.error(chatDirectErrorMessage(error));
}

/**
 * The reader's direct messages and group chats, most recent activity first.
 * CHANNEL_CHANGED and UNREAD_CHANGED mark it stale, so it refetches while shown.
 */
export function useChatDirectConversations(enabled: boolean = true) {
  const orgId: string | null = useActiveOrganizationId();
  return useQuery<ChatDirectConversation[]>({
    queryKey: chatKeys.directList(orgId ?? ""),
    queryFn: listChatDirectConversations,
    enabled: enabled && !!orgId,
  });
}

/** One conversation of the reader, seeded from the inbox while it has it. */
export function useChatDirectConversation(channelId: string | null) {
  const orgId: string | null = useActiveOrganizationId();
  const queryClient: QueryClient = useQueryClient();
  return useQuery<ChatDirectConversation>({
    queryKey: chatKeys.direct(orgId ?? "", channelId ?? ""),
    queryFn: () => getChatDirectConversation(channelId as string),
    enabled: !!orgId && !!channelId,
    initialData: () =>
      queryClient
        .getQueryData<ChatDirectConversation[]>(chatKeys.directList(orgId ?? ""))
        ?.find((conversation) => conversation.id === channelId),
    initialDataUpdatedAt: () =>
      queryClient.getQueryState(chatKeys.directList(orgId ?? ""))?.dataUpdatedAt,
  });
}

/**
 * The members of a conversation with their online state, which the composer
 * offers for `@`: the server lists a direct conversation's own members only.
 */
export function useChatDirectMembers(channelId: string | null) {
  const orgId: string | null = useActiveOrganizationId();
  return useQuery<ChatMemberResponse[]>({
    queryKey: chatKeys.channelMembers(orgId ?? "", channelId ?? ""),
    queryFn: () => listChatMembers(channelId as string),
    enabled: !!orgId && !!channelId,
  });
}

/**
 * The unread messages of the reader's direct conversations, from the counts
 * and the channel list the Chat tab keeps live anyway: a readable channel the
 * channel list does not hold is a direct conversation.
 */
export function useChatDirectUnread(): ChatDirectUnread {
  const unread = useChatUnread().data;
  const channels = useChatChannels().data;
  return useMemo(() => chatDirectUnread(unread, channels), [unread, channels]);
}

async function refreshDirect(
  queryClient: QueryClient,
  orgId: string,
  channelId?: string
): Promise<void> {
  await Promise.all([
    queryClient.invalidateQueries({ queryKey: chatKeys.directList(orgId) }),
    channelId
      ? queryClient.invalidateQueries({ queryKey: chatKeys.direct(orgId, channelId) })
      : undefined,
    // The change wrote a system message the conversation shows.
    channelId
      ? queryClient.invalidateQueries({ queryKey: chatKeys.channel(orgId, channelId) })
      : undefined,
    queryClient.invalidateQueries({ queryKey: chatKeys.unread(orgId) }),
  ]);
}

function useConversationMutation<TVariables>(
  mutationFn: (variables: TVariables) => Promise<ChatDirectConversation>
) {
  const queryClient: QueryClient = useQueryClient();
  const orgId: string | null = useActiveOrganizationId();
  return useMutation({
    mutationFn,
    onSuccess: async (conversation: ChatDirectConversation) => {
      const organizationId: string = requireOrgId(orgId);
      queryClient.setQueryData(chatKeys.direct(organizationId, conversation.id), conversation);
      await refreshDirect(queryClient, organizationId, conversation.id);
    },
    onError: toastError,
  });
}

/** Opens the direct message with one person, creating it the first time. */
export function useOpenChatDirect() {
  return useConversationMutation((userId: string) => openChatDirect(userId));
}

/** Creates a group chat the reader owns. */
export function useCreateChatGroup() {
  return useConversationMutation(({ name, userIds }: { name: string | null; userIds: string[] }) =>
    createChatGroup(name, userIds)
  );
}

export function useRenameChatGroup() {
  return useConversationMutation(({ channelId, name }: { channelId: string; name: string }) =>
    renameChatGroup(channelId, name)
  );
}

export function useAddChatGroupMembers() {
  return useConversationMutation(
    ({ channelId, userIds }: { channelId: string; userIds: string[] }) =>
      addChatGroupMembers(channelId, userIds)
  );
}

export function useRemoveChatGroupMember() {
  const queryClient: QueryClient = useQueryClient();
  const orgId: string | null = useActiveOrganizationId();
  return useMutation({
    mutationFn: ({ channelId, userId }: { channelId: string; userId: string }) =>
      removeChatGroupMember(channelId, userId),
    onSuccess: async (_: void, { channelId }: { channelId: string; userId: string }) =>
      refreshDirect(queryClient, requireOrgId(orgId), channelId),
    onError: toastError,
  });
}

/** Leaving or deleting a group: either way the reader loses it, so its content leaves the caches. */
function useEndChatGroup(end: (channelId: string) => Promise<void>) {
  const queryClient: QueryClient = useQueryClient();
  const orgId: string | null = useActiveOrganizationId();
  return useMutation({
    mutationFn: end,
    onSuccess: async (_: void, channelId: string) => {
      const organizationId: string = requireOrgId(orgId);
      queryClient.removeQueries({ queryKey: chatKeys.channel(organizationId, channelId) });
      queryClient.removeQueries({ queryKey: chatKeys.direct(organizationId, channelId) });
      queryClient.removeQueries({
        queryKey: chatKeys.channelReadReceipts(organizationId, channelId),
      });
      await refreshDirect(queryClient, organizationId);
    },
    onError: toastError,
  });
}

export function useLeaveChatGroup() {
  return useEndChatGroup(leaveChatGroup);
}

export function useDeleteChatGroup() {
  return useEndChatGroup(deleteChatGroup);
}

/** Forwards a message to up to five conversations; the copies arrive in open lists like any message. */
export function useForwardChatMessage() {
  const queryClient: QueryClient = useQueryClient();
  const orgId: string | null = useActiveOrganizationId();
  return useMutation({
    mutationFn: ({ messageId, channelIds }: { messageId: string; channelIds: string[] }) =>
      forwardChatMessage(messageId, channelIds),
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: chatKeys.directList(requireOrgId(orgId)) });
    },
    onError: toastError,
  });
}

/**
 * Messages of the reader's own direct messages and group chats that match
 * `q`, newest first (the first page), from `CHAT_SEARCH_MIN` characters; the
 * caller debounces.
 */
export function useChatDirectSearch(q: string) {
  const orgId: string | null = useActiveOrganizationId();
  const text: string = q.trim();
  return useQuery<ChatMessageResponse[]>({
    queryKey: [...chatKeys.directAll(orgId ?? ""), "search", text],
    queryFn: async () =>
      (
        await searchChatMessages(
          { q: text, channelId: null, authorId: null, direct: true },
          undefined
        )
      ).items,
    enabled: !!orgId && text.length >= CHAT_SEARCH_MIN,
  });
}
