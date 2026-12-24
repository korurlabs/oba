import { api } from "@/lib/api/client";
import { API_ROUTES } from "@/lib/api-routes";
import { filterEmptyValues } from "@/lib/filter-utils";
import type { ApiResponse } from "@oba/shared/schema";
import type { OrganizationGroup } from "@oba/shared/features/organizations/schemas";
import type {
  ChatChannelCreateRequest,
  ChatChannelMembersRequest,
  ChatChannelMessageQueryParams,
  ChatChannelResponse,
  ChatChannelUpdateRequest,
  ChatSpaceCreateRequest,
  ChatSpaceLayoutRequest,
  ChatSpaceNameRequest,
  ChatSpaceOrderRequest,
  ChatSpaceOrganizationGroupsRequest,
  ChatSpaceResponse,
  ChatDirectConversationResponse,
  ChatGroupCreateRequest,
  ChatMemberResponse,
  ChatMembersParams,
  ChatMessageCreateRequest,
  ChatMessageForwardRequest,
  ChatMessagePage,
  ChatMessageQueryParams,
  ChatMessageResponse,
  ChatMessageUpdateRequest,
  ChatPinsParams,
  ChatReactionSummaryResponse,
  ChatReadReceiptsResponse,
  ChatReadStateRequest,
  ChatSearchParams,
  ChatThreadCreateRequest,
  ChatThreadListParams,
  ChatThreadPage,
  ChatThreadResponse,
  ChatThreadStatusUpdateRequest,
  ChatThreadUpdateRequest,
  ChatUnreadResponse,
} from "../schemas";

// ── Envelope ────────────────────────────────────────────────────────

/** The `data` of a successful envelope; a success without data is a broken contract. */
export function requireChatData<T>(response: ApiResponse<T>): T {
  if (response.data === undefined || response.data === null) {
    throw new Error(`Chat response without data: ${response.message}`);
  }
  return response.data;
}

// ── Channels ────────────────────────────────────────────────────────

/** The channels the reader sees, in creation order. */
export async function listChatChannels() {
  const res = await api.get<ApiResponse<ChatChannelResponse[]>>(API_ROUTES.chat.channels);
  return res.data;
}

/** OWNER and ADMIN; 201 with the channel. */
export async function createChatChannel(data: ChatChannelCreateRequest) {
  const res = await api.post<ApiResponse<ChatChannelResponse>>(API_ROUTES.chat.channels, data);
  return res.data;
}

/** OWNER and ADMIN; 422 `KAZ_VAL_051` or `KAZ_VAL_053` for a refused visibility or purpose change. */
export async function updateChatChannel(channelId: string, data: ChatChannelUpdateRequest) {
  const res = await api.put<ApiResponse<ChatChannelResponse>>(API_ROUTES.chat.channel(channelId), data);
  return res.data;
}

/** OWNER and ADMIN; the channel and its content are hidden, not erased. */
export async function deleteChatChannel(channelId: string): Promise<void> {
  await api.delete(API_ROUTES.chat.channel(channelId));
}

/** OWNER and ADMIN; adds users to a private channel (422 `KAZ_VAL_052` for a public one). */
export async function addChatChannelMembers(channelId: string, data: ChatChannelMembersRequest) {
  const res = await api.put<ApiResponse<ChatChannelResponse>>(API_ROUTES.chat.channelMembers(channelId), data);
  return res.data;
}

/** OWNER and ADMIN, or the user leaving; 422 `KAZ_VAL_052` for a public channel. */
export async function removeChatChannelMember(channelId: string, userId: string): Promise<void> {
  await api.delete(API_ROUTES.chat.channelMember(channelId, userId));
}

// ── Spaces and space groups (writes: OWNER and ADMIN) ───────────────

/** The reader's spaces by position; OWNER and ADMIN get every space. */
export async function listChatSpaces() {
  const res = await api.get<ApiResponse<ChatSpaceResponse[]>>(API_ROUTES.chat.spaces);
  return res.data;
}

/** 201 with the space; 422 `KAZ_VAL_121` at the space limit. */
export async function createChatSpace(data: ChatSpaceCreateRequest) {
  const res = await api.post<ApiResponse<ChatSpaceResponse>>(API_ROUTES.chat.spaces, data);
  return res.data;
}

export async function renameChatSpace(spaceId: string, data: ChatSpaceNameRequest) {
  const res = await api.put<ApiResponse<ChatSpaceResponse>>(API_ROUTES.chat.space(spaceId), data);
  return res.data;
}

/** 409 `KAZ_STA_045` while the space holds a channel. */
export async function deleteChatSpace(spaceId: string): Promise<void> {
  await api.delete(API_ROUTES.chat.space(spaceId));
}

export async function addChatSpaceMembers(spaceId: string, data: ChatChannelMembersRequest) {
  const res = await api.put<ApiResponse<ChatSpaceResponse>>(API_ROUTES.chat.spaceMembers(spaceId), data);
  return res.data;
}

/** OWNER and ADMIN remove anyone; a member only themselves. */
export async function removeChatSpaceMember(spaceId: string, userId: string): Promise<void> {
  await api.delete(API_ROUTES.chat.spaceMember(spaceId, userId));
}

export async function addChatSpaceOrganizationGroups(spaceId: string, data: ChatSpaceOrganizationGroupsRequest) {
  const res = await api.put<ApiResponse<ChatSpaceResponse>>(API_ROUTES.chat.spaceOrganizationGroups(spaceId), data);
  return res.data;
}

export async function removeChatSpaceOrganizationGroup(spaceId: string, groupId: string): Promise<void> {
  await api.delete(API_ROUTES.chat.spaceOrganizationGroup(spaceId, groupId));
}

/** 409 `KAZ_STA_048` when the list is not exactly the live spaces. */
export async function orderChatSpaces(data: ChatSpaceOrderRequest) {
  const res = await api.put<ApiResponse<ChatSpaceResponse[]>>(API_ROUTES.chat.spacesOrder, data);
  return res.data;
}

/** 409 `KAZ_STA_048` when the layout is stale. */
export async function updateChatSpaceLayout(spaceId: string, data: ChatSpaceLayoutRequest) {
  const res = await api.put<ApiResponse<ChatSpaceResponse>>(API_ROUTES.chat.spaceLayout(spaceId), data);
  return res.data;
}

/** 201 with the space; 422 `KAZ_VAL_124` at the group limit. */
export async function createChatSpaceGroup(spaceId: string, data: ChatSpaceNameRequest) {
  const res = await api.post<ApiResponse<ChatSpaceResponse>>(API_ROUTES.chat.spaceGroups(spaceId), data);
  return res.data;
}

export async function renameChatSpaceGroup(spaceGroupId: string, data: ChatSpaceNameRequest) {
  const res = await api.put<ApiResponse<ChatSpaceResponse>>(API_ROUTES.chat.spaceGroup(spaceGroupId), data);
  return res.data;
}

/** Its channels move to the top of the space. */
export async function deleteChatSpaceGroup(spaceGroupId: string): Promise<void> {
  await api.delete(API_ROUTES.chat.spaceGroup(spaceGroupId));
}

/** The organization's groups (OWNER and ADMIN), which a space can be assigned to. */
export async function listChatOrganizationGroups(organizationId: string) {
  const res = await api.get<ApiResponse<OrganizationGroup[]>>(API_ROUTES.organizationGroups(organizationId));
  return res.data;
}

// ── Messages ────────────────────────────────────────────────────────

/** A channel page, oldest first; no cursor asks for the newest page. */
export async function listChannelMessages(params: ChatChannelMessageQueryParams) {
  const res = await api.get<ApiResponse<ChatMessagePage>>(API_ROUTES.chat.messages, {
    params: filterEmptyValues(params),
  });
  return res.data;
}

/** A thread page, oldest first; no cursor asks for the newest page. */
export async function listThreadMessages(threadId: string, params: ChatMessageQueryParams) {
  const res = await api.get<ApiResponse<ChatMessagePage>>(API_ROUTES.chat.threadMessages(threadId), {
    params: filterEmptyValues(params),
  });
  return res.data;
}

/** One message as the reader sees it (mentions, `canOpen`, `reactedByMe`); 404 once deleted. */
export async function getChatMessage(messageId: string) {
  const res = await api.get<ApiResponse<ChatMessageResponse>>(API_ROUTES.chat.message(messageId));
  return res.data;
}

/**
 * Sends a message: a multipart body with the JSON part `message` and one
 * `files` part per file. A failed upload fails the whole send.
 */
export async function createChatMessage(data: ChatMessageCreateRequest, files: File[]) {
  const formData = new FormData();
  formData.append("message", new Blob([JSON.stringify(data)], { type: "application/json" }));
  files.forEach((file) => {
    formData.append("files", file);
  });
  const res = await api.post<ApiResponse<ChatMessageResponse>>(API_ROUTES.chat.messages, formData, {
    headers: { "Content-Type": "multipart/form-data" },
  });
  return res.data;
}

export async function updateChatMessage(messageId: string, data: ChatMessageUpdateRequest) {
  const res = await api.put<ApiResponse<ChatMessageResponse>>(API_ROUTES.chat.message(messageId), data);
  return res.data;
}

export async function deleteChatMessage(messageId: string): Promise<void> {
  await api.delete(API_ROUTES.chat.message(messageId));
}

/** Adds the reader's reaction (idempotent); returns the message's reactions. */
export async function addChatReaction(messageId: string, emoji: string) {
  const res = await api.post<ApiResponse<ChatReactionSummaryResponse[]>>(API_ROUTES.chat.reactions(messageId), {
    emoji,
  });
  return res.data;
}

/** Removes the reader's reaction (idempotent); returns the message's reactions. */
export async function removeChatReaction(messageId: string, emoji: string) {
  const res = await api.delete<ApiResponse<ChatReactionSummaryResponse[]>>(API_ROUTES.chat.reactions(messageId), {
    params: { emoji },
  });
  return res.data;
}

export async function pinChatMessage(messageId: string) {
  const res = await api.put<ApiResponse<ChatMessageResponse>>(API_ROUTES.chat.pin(messageId));
  return res.data;
}

export async function unpinChatMessage(messageId: string) {
  const res = await api.delete<ApiResponse<ChatMessageResponse>>(API_ROUTES.chat.pin(messageId));
  return res.data;
}

/** Pinned messages, newest pin first; `hasOlder` means more pins. */
export async function listChatPins(params: ChatPinsParams) {
  const res = await api.get<ApiResponse<ChatMessagePage>>(API_ROUTES.chat.pins, {
    params: filterEmptyValues(params),
  });
  return res.data;
}

/** Matches in one channel and its threads, or in every readable channel without `channelId`; newest first. */
export async function searchChatMessages(params: ChatSearchParams) {
  const res = await api.get<ApiResponse<ChatMessagePage>>(API_ROUTES.chat.search, {
    params: filterEmptyValues(params),
  });
  return res.data;
}

// ── Members and read state ──────────────────────────────────────────

/**
 * Active members, online first; `search` matches name or email. With
 * `channelId` a private channel's members, or with `authorsOnly` the
 * channel's message authors. Not paged.
 */
export async function listChatMembers(params: ChatMembersParams = {}) {
  const res = await api.get<ApiResponse<ChatMemberResponse[]>>(API_ROUTES.chat.members, {
    params: filterEmptyValues(params),
  });
  return res.data;
}

export async function getChatUnread() {
  const res = await api.get<ApiResponse<ChatUnreadResponse>>(API_ROUTES.chat.unread);
  return res.data;
}

/** Moves the reader's position forward (an older message is ignored); returns the new counts. */
export async function markChatRead(data: ChatReadStateRequest) {
  const res = await api.put<ApiResponse<ChatUnreadResponse>>(API_ROUTES.chat.readState, data);
  return res.data;
}

/**
 * Every reader of the channel (no `threadId`) or of a thread with their read
 * position: one request per conversation, from which every message's read
 * receipt is worked out.
 */
export async function getChatReadReceipts(channelId: string, threadId: string | null) {
  const res = await api.get<ApiResponse<ChatReadReceiptsResponse>>(API_ROUTES.chat.readReceipts, {
    params: filterEmptyValues({ channelId, threadId: threadId ?? undefined }),
  });
  return res.data;
}

// ── Threads ─────────────────────────────────────────────────────────

/** 201 with the thread; 409 `KAZ_STA_013` with `errorValues.threadId` when the message has one. */
export async function createChatThread(data: ChatThreadCreateRequest) {
  const res = await api.post<ApiResponse<ChatThreadResponse>>(API_ROUTES.chat.threads, data);
  return res.data;
}

/** Threads by most recent activity first. */
export async function listChatThreads(params: ChatThreadListParams) {
  const res = await api.get<ApiResponse<ChatThreadPage>>(API_ROUTES.chat.threads, {
    params: filterEmptyValues(params),
  });
  return res.data;
}

export async function getChatThread(threadId: string) {
  const res = await api.get<ApiResponse<ChatThreadResponse>>(API_ROUTES.chat.thread(threadId));
  return res.data;
}

export async function updateChatThread(threadId: string, data: ChatThreadUpdateRequest) {
  const res = await api.put<ApiResponse<ChatThreadResponse>>(API_ROUTES.chat.thread(threadId), data);
  return res.data;
}

/**
 * Close, Reopen, Archive or Unarchive (creator, OWNER or ADMIN). The current
 * status is a no-op that returns the thread; 409 `KAZ_STA_014` when a closed
 * thread is archived.
 */
export async function changeChatThreadStatus(threadId: string, data: ChatThreadStatusUpdateRequest) {
  const res = await api.put<ApiResponse<ChatThreadResponse>>(API_ROUTES.chat.threadStatus(threadId), data);
  return res.data;
}

export async function joinChatThread(threadId: string) {
  const res = await api.put<ApiResponse<ChatThreadResponse>>(API_ROUTES.chat.threadMembership(threadId));
  return res.data;
}

export async function leaveChatThread(threadId: string) {
  const res = await api.delete<ApiResponse<ChatThreadResponse>>(API_ROUTES.chat.threadMembership(threadId));
  return res.data;
}

// ── Direct messages ─────────────────────────────────────────────────

/** The reader's direct messages and group chats, most recent activity first, each with its newest message. */
export async function listChatDirectConversations() {
  const res = await api.get<ApiResponse<ChatDirectConversationResponse[]>>(API_ROUTES.chat.direct);
  return res.data;
}

/** One conversation of the reader; 404 `KAZ_NOT_015` when the reader is not in it. */
export async function getChatDirectConversation(channelId: string) {
  const res = await api.get<ApiResponse<ChatDirectConversationResponse>>(API_ROUTES.chat.directConversation(channelId));
  return res.data;
}

/** The direct message with one person, created the first time; the same one on every later call. */
export async function openChatDirect(userId: string) {
  const res = await api.post<ApiResponse<ChatDirectConversationResponse>>(API_ROUTES.chat.direct, { userId });
  return res.data;
}

/** A group chat the reader owns, with 2 to 31 other people; 422 `KAZ_VAL_064` otherwise. */
export async function createChatGroup(data: ChatGroupCreateRequest) {
  const res = await api.post<ApiResponse<ChatDirectConversationResponse>>(API_ROUTES.chat.directGroups, data);
  return res.data;
}

/** Owner only (403 `KAZ_SEC_014`); a blank name removes it. */
export async function renameChatGroup(channelId: string, name: string) {
  const res = await api.put<ApiResponse<ChatDirectConversationResponse>>(API_ROUTES.chat.directConversation(channelId), {
    name,
  });
  return res.data;
}

/** Owner only; people already in the group are skipped. */
export async function addChatGroupMembers(channelId: string, userIds: string[]) {
  const res = await api.put<ApiResponse<ChatDirectConversationResponse>>(API_ROUTES.chat.directMembers(channelId), {
    userIds,
  });
  return res.data;
}

/** Owner only; the removed member loses the group and its history. */
export async function removeChatGroupMember(channelId: string, userId: string): Promise<void> {
  await api.delete(API_ROUTES.chat.directMember(channelId, userId));
}

/** Any member; an owner hands the group to the longest-standing member, the last member deletes it. */
export async function leaveChatGroup(channelId: string): Promise<void> {
  await api.delete(API_ROUTES.chat.directMembership(channelId));
}

/** Owner only; the group is gone for everyone. */
export async function deleteChatGroup(channelId: string): Promise<void> {
  await api.delete(API_ROUTES.chat.directConversation(channelId));
}

/** Posts a copy of the message, marked forwarded, in each conversation; it names nobody and notifies no one it names. */
export async function forwardChatMessage(messageId: string, data: ChatMessageForwardRequest) {
  const res = await api.post<ApiResponse<ChatMessageResponse[]>>(API_ROUTES.chat.forward(messageId), data);
  return res.data;
}
