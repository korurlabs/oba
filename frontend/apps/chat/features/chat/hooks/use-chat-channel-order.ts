"use client";

import { useMemo } from "react";
import { useGetMe } from "@oba/shared/features/users/hooks/use-get-me";
import type { UserPreferences } from "@oba/shared/features/users/schema";
import { ChatChannelType, type ChatChannelResponse } from "../schemas";
import { useChatChannels } from "./use-chat-channels";
import { useChatOrganizationId } from "./use-chat-messages";

/** Key in `userPreferences`: the reader's channel order per organization, `{ [orgId]: channelId[] }`. */
const CHAT_CHANNEL_ORDER_KEY = "chatChannelOrder";

/** The saved channel order of one organization; empty when none is saved or the value is not a list of ids. */
export function savedChatChannelOrder(
  preferences: UserPreferences | null | undefined,
  orgId: string
): string[] {
  const byOrganization = preferences?.[CHAT_CHANNEL_ORDER_KEY];
  if (!byOrganization || typeof byOrganization !== "object") return [];
  const order = (byOrganization as Record<string, unknown>)[orgId];
  return Array.isArray(order) ? order.filter((id): id is string => typeof id === "string") : [];
}

/**
 * The channels in the reader's order: the saved ids first, then every other
 * channel in server (creation) order. A saved id the reader no longer sees
 * (deleted, left, made private) is skipped, and a repeated id counts once.
 */
export function orderChatChannels(
  channels: ChatChannelResponse[],
  savedOrder: string[]
): ChatChannelResponse[] {
  const byId = new Map(channels.map((channel) => [channel.id, channel]));
  const placed = new Set<string>();
  const ordered: ChatChannelResponse[] = [];
  for (const id of savedOrder) {
    const channel = byId.get(id);
    if (!channel || placed.has(id)) continue;
    placed.add(id);
    ordered.push(channel);
  }
  for (const channel of channels) {
    if (!placed.has(channel.id)) ordered.push(channel);
  }
  return ordered;
}

/**
 * The first text channel the reader can read in their order. OWNER and ADMIN see private channels they are
 * not on (`member` false) and read none of their content, so such a channel
 * is never opened by default; a voice channel holds no messages to open.
 */
export function firstReadableChatChannel(
  ordered: ChatChannelResponse[],
  excludeIds: ReadonlySet<string> = new Set()
): ChatChannelResponse | undefined {
  return ordered.find(
    (channel) =>
      channel.member &&
      channel.type === ChatChannelType.TEXT &&
      !excludeIds.has(channel.id)
  );
}

/**
 * The channels in the order the reader saved for this organization, which is
 * a preference of the user (`userPreferences`). Nothing here changes the
 * saved order.
 */
export function useChatChannelOrder() {
  const orgId = useChatOrganizationId();
  const channelsQuery = useChatChannels();
  const meQuery = useGetMe();
  const preferences = meQuery.data?.data?.userPreferences;

  const channels = useMemo(
    () => orderChatChannels(channelsQuery.data ?? [], orgId ? savedChatChannelOrder(preferences, orgId) : []),
    [channelsQuery.data, preferences, orgId]
  );

  return {
    ...channelsQuery,
    channels,
    /** The saved order is loaded, or could not be: then the channels keep server order. */
    orderKnown: meQuery.isSuccess || meQuery.isError,
  };
}
