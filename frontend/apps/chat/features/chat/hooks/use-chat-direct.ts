"use client";

import { useEffect, useMemo } from "react";
import { useMutation, useQuery, useQueryClient, type QueryClient } from "@tanstack/react-query";
import { useTranslations } from "next-intl";
import { toast } from "sonner";
import { isApiError } from "@oba/shared/api/axios";
import {
  addChatGroupMembers,
  createChatGroup,
  createChatMessage,
  deleteChatGroup,
  forwardChatMessage,
  getChatDirectConversation,
  leaveChatGroup,
  listChatDirectConversations,
  markChatRead,
  openChatDirect,
  removeChatGroupMember,
  renameChatGroup,
  requireChatData,
  searchChatMessages,
} from "../api";
import { chatDirectUnread } from "../lib/chat-direct";
import { chatDirectPanel } from "../lib/chat-direct-panel";
import {
  CHAT_ERROR_CODES,
  CHAT_SEARCH_MIN,
  type ChatDirectConversationResponse,
  type ChatGroupCreateRequest,
  type ChatUnreadResponse,
} from "../schemas";
import { CHAT_KEYS } from "./query-keys";
import { useChatChannels } from "./use-chat-channels";
import { useChatOrganizationId } from "./use-chat-messages";
import { useChatUnread } from "./use-mark-read";

function requireOrgId(orgId: string | undefined): string {
  if (!orgId) throw new Error("No active organization for the chat");
  return orgId;
}

/**
 * The toast of a refused direct or group write: the app's own text for a
 * person without Chat access, whom the server names only as lacking "this
 * app", else the server's message, which is already in the reader's language.
 */
function useToastDirectError(): (error: Error) => void {
  const t = useTranslations("chat.direct");
  return (error) => {
    toast.error(isApiError(error, CHAT_ERROR_CODES.memberWithoutChatAccess) ? t("noChatAccess") : error.message);
  };
}

/**
 * The reader's direct messages and group chats, most recent activity first.
 * Realtime marks it stale (CHANNEL_CHANGED of a conversation, UNREAD_CHANGED
 * after a new message), so it refetches while shown; `enabled` false only
 * reads what is cached.
 */
export function useChatDirectConversations(enabled = true) {
  const orgId = useChatOrganizationId();
  return useQuery({
    queryKey: CHAT_KEYS.directList(orgId ?? ""),
    queryFn: async () => requireChatData(await listChatDirectConversations()),
    enabled: !!orgId && enabled,
  });
}

/** One conversation of the reader, seeded from the inbox while it has it. */
export function useChatDirectConversation(channelId: string | null) {
  const orgId = useChatOrganizationId();
  const queryClient = useQueryClient();
  return useQuery({
    queryKey: CHAT_KEYS.direct(orgId ?? "", channelId ?? ""),
    queryFn: async () => requireChatData(await getChatDirectConversation(channelId as string)),
    enabled: !!orgId && !!channelId,
    initialData: () =>
      queryClient
        .getQueryData<ChatDirectConversationResponse[]>(CHAT_KEYS.directList(orgId ?? ""))
        ?.find((conversation) => conversation.id === channelId),
    initialDataUpdatedAt: () => queryClient.getQueryState(CHAT_KEYS.directList(orgId ?? ""))?.dataUpdatedAt,
  });
}

/**
 * The unread state of the reader's direct conversations, from the counts and
 * the channel list the sidebar keeps live anyway: a readable channel missing
 * from the channel list is a direct conversation, since the list never holds
 * one. So the badge costs no request of its own.
 */
export function useChatDirectUnread() {
  const unread = useChatUnread().data;
  const channels = useChatChannels().data;
  return useMemo(() => chatDirectUnread(unread, channels), [unread, channels]);
}

/**
 * Whether a conversation is gone for the reader: deleted, or they left or
 * were removed. The detail query answers 404 `KAZ_NOT_015` then, while React
 * Query still holds its last data, so a shown conversation checks this before
 * that data. Its messages and read receipts leave the caches; the detail
 * itself stays while it is shown, since removing an observed query fetches
 * it again.
 */
export function useChatDirectGone(channelId: string, isError: boolean, error: unknown): boolean {
  const queryClient = useQueryClient();
  const orgId = useChatOrganizationId();
  const gone = isError && isApiError(error, CHAT_ERROR_CODES.channelNotFound);
  useEffect(() => {
    if (!gone || !orgId) return;
    queryClient.removeQueries({ queryKey: CHAT_KEYS.channel(orgId, channelId) });
    queryClient.removeQueries({ queryKey: CHAT_KEYS.channelReadReceipts(orgId, channelId) });
  }, [gone, orgId, channelId, queryClient]);
  return gone;
}

/** After any change of a conversation: the inbox and its detail are read again. */
async function refreshDirect(queryClient: QueryClient, orgId: string, channelId?: string): Promise<void> {
  await Promise.all([
    queryClient.invalidateQueries({ queryKey: CHAT_KEYS.directList(orgId) }),
    channelId ? queryClient.invalidateQueries({ queryKey: CHAT_KEYS.direct(orgId, channelId) }) : undefined,
    // The change wrote a system message the conversation shows.
    channelId ? queryClient.invalidateQueries({ queryKey: CHAT_KEYS.channel(orgId, channelId) }) : undefined,
    queryClient.invalidateQueries({ queryKey: CHAT_KEYS.unread(orgId) }),
  ]);
}

/** Puts a conversation the server answered with into the caches, so it opens at once. */
function storeConversation(queryClient: QueryClient, orgId: string, conversation: ChatDirectConversationResponse) {
  queryClient.setQueryData(CHAT_KEYS.direct(orgId, conversation.id), conversation);
}

/** Opens the direct message with one person, creating it the first time. */
export function useOpenChatDirect() {
  const toastError = useToastDirectError();
  const queryClient = useQueryClient();
  const orgId = useChatOrganizationId();
  return useMutation({
    mutationFn: async (userId: string) => requireChatData(await openChatDirect(userId)),
    onSuccess: async (conversation: ChatDirectConversationResponse) => {
      const organizationId = requireOrgId(orgId);
      storeConversation(queryClient, organizationId, conversation);
      await refreshDirect(queryClient, organizationId);
    },
    onError: toastError,
  });
}

/** Creates a group chat the reader owns. */
export function useCreateChatGroup() {
  const toastError = useToastDirectError();
  const queryClient = useQueryClient();
  const orgId = useChatOrganizationId();
  return useMutation({
    mutationFn: async (data: ChatGroupCreateRequest) => requireChatData(await createChatGroup(data)),
    onSuccess: async (conversation: ChatDirectConversationResponse) => {
      const organizationId = requireOrgId(orgId);
      storeConversation(queryClient, organizationId, conversation);
      await refreshDirect(queryClient, organizationId);
    },
    onError: toastError,
  });
}

export function useRenameChatGroup() {
  const toastError = useToastDirectError();
  const queryClient = useQueryClient();
  const orgId = useChatOrganizationId();
  return useMutation({
    mutationFn: async ({ channelId, name }: { channelId: string; name: string }) =>
      requireChatData(await renameChatGroup(channelId, name)),
    onSuccess: async (conversation: ChatDirectConversationResponse) => {
      const organizationId = requireOrgId(orgId);
      storeConversation(queryClient, organizationId, conversation);
      await refreshDirect(queryClient, organizationId, conversation.id);
    },
    onError: toastError,
  });
}

export function useAddChatGroupMembers() {
  const toastError = useToastDirectError();
  const queryClient = useQueryClient();
  const orgId = useChatOrganizationId();
  return useMutation({
    mutationFn: async ({ channelId, userIds }: { channelId: string; userIds: string[] }) =>
      requireChatData(await addChatGroupMembers(channelId, userIds)),
    onSuccess: async (conversation: ChatDirectConversationResponse) => {
      const organizationId = requireOrgId(orgId);
      storeConversation(queryClient, organizationId, conversation);
      await refreshDirect(queryClient, organizationId, conversation.id);
    },
    onError: toastError,
  });
}

export function useRemoveChatGroupMember() {
  const toastError = useToastDirectError();
  const queryClient = useQueryClient();
  const orgId = useChatOrganizationId();
  return useMutation({
    mutationFn: async ({ channelId, userId }: { channelId: string; userId: string }) => {
      await removeChatGroupMember(channelId, userId);
    },
    onSuccess: async (_: void, { channelId }) => refreshDirect(queryClient, requireOrgId(orgId), channelId),
    onError: toastError,
  });
}

/** Leaves a group, or deletes it (owner): either way the reader loses it, so its content leaves the caches. */
function useEndChatGroup(end: (channelId: string) => Promise<void>) {
  const toastError = useToastDirectError();
  const queryClient = useQueryClient();
  const orgId = useChatOrganizationId();
  return useMutation({
    mutationFn: end,
    onSuccess: async (_: void, channelId: string) => {
      const organizationId = requireOrgId(orgId);
      queryClient.removeQueries({ queryKey: CHAT_KEYS.channel(organizationId, channelId) });
      queryClient.removeQueries({ queryKey: CHAT_KEYS.direct(organizationId, channelId) });
      queryClient.removeQueries({ queryKey: CHAT_KEYS.channelReadReceipts(organizationId, channelId) });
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

/**
 * Forwards a message to up to `CHAT_FORWARD_MAX_TARGETS` conversations. The
 * copies reach open lists through MESSAGE_CREATED like any message.
 */
export function useForwardChatMessage() {
  const toastError = useToastDirectError();
  const queryClient = useQueryClient();
  const orgId = useChatOrganizationId();
  return useMutation({
    mutationFn: async ({ messageId, channelIds }: { messageId: string; channelIds: string[] }) =>
      requireChatData(await forwardChatMessage(messageId, { channelIds })),
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: CHAT_KEYS.directList(requireOrgId(orgId)) });
    },
    onError: toastError,
  });
}

/**
 * Messages someone from their profile card, as Teams does: opens the direct
 * message with them (the one they already share with the reader, or a new
 * one), sends the quick message when there is one, and shows the
 * conversation in the panel at its newest message. The quick message is
 * marked read, so the conversation opens at it rather than at an older
 * unread divider.
 */
export function useQuickChatDirectMessage() {
  const toastError = useToastDirectError();
  const queryClient = useQueryClient();
  const orgId = useChatOrganizationId();
  return useMutation({
    mutationFn: async ({ userId, text }: { userId: string; text: string }) => {
      const conversation = requireChatData(await openChatDirect(userId));
      const content = text.trim();
      if (content) {
        const message = requireChatData(
          await createChatMessage(
            { channelId: conversation.id, content, threadId: null, clientNonce: crypto.randomUUID() },
            [],
          ),
        );
        const unread = requireChatData(
          await markChatRead({ channelId: conversation.id, threadId: null, lastReadMessageId: message.id }),
        );
        queryClient.setQueryData<ChatUnreadResponse>(CHAT_KEYS.unread(requireOrgId(orgId)), unread);
      }
      return conversation;
    },
    onSuccess: async (conversation: ChatDirectConversationResponse) => {
      const organizationId = requireOrgId(orgId);
      storeConversation(queryClient, organizationId, conversation);
      // The list opens at the newest page, which now ends with the quick message.
      await queryClient.invalidateQueries({ queryKey: CHAT_KEYS.channel(organizationId, conversation.id) });
      chatDirectPanel.show({ kind: "conversation", id: conversation.id });
      await refreshDirect(queryClient, organizationId, conversation.id);
    },
    onError: toastError,
  });
}

/** How many message matches the inbox search shows. */
const DIRECT_SEARCH_LIMIT = 20;

/**
 * Messages of the reader's own direct messages and group chats that match
 * `q`, newest first, from `CHAT_SEARCH_MIN` characters; the caller debounces.
 */
export function useChatDirectSearch(q: string) {
  const orgId = useChatOrganizationId();
  const text = q.trim();
  return useQuery({
    queryKey: CHAT_KEYS.search(orgId ?? "", text, null, "direct"),
    queryFn: async () =>
      requireChatData(await searchChatMessages({ q: text, direct: true, limit: DIRECT_SEARCH_LIMIT })).items,
    enabled: !!orgId && text.length >= CHAT_SEARCH_MIN,
  });
}
