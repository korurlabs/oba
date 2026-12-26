/**
 * The sidebar's model of chat spaces: which space the channel column shows,
 * a space's channels in its shared order, and the counts on the rail.
 *
 * Not marked "use client", so the pages and tests can call it anywhere.
 */
import type { UserPreferences } from "@oba/shared/features/users/schema";
import {
  ChatChannelType,
  type ChatChannelResponse,
  type ChatSpaceGroup,
  type ChatSpaceResponse,
  type ChatUnreadResponse,
} from "../schemas";
import { chatRouteChannel } from "./chat-route";

/** The rail's first entry: direct messages and group chats. It is no ChatSpace. */
export const CHAT_PRIVATE_SPACE = "private";

/** A direct message or group chat as a page of its own. */
export const CHAT_DIRECT_PATH = "/direct";

export function chatDirectPath(channelId: string): string {
  return `${CHAT_DIRECT_PATH}/${encodeURIComponent(channelId)}`;
}

/** Key in `userPreferences`: the ids of the space groups the reader closed. */
export const CHAT_COLLAPSED_SPACE_GROUPS_KEY = "chatCollapsedSpaceGroups";

/** A space the reader picked on the rail, and the path it was picked for. */
export interface ChatSpaceChoice {
  spaceId: string;
  atPath: string;
  /** The reader has been on `atPath` since the pick; false while its navigation is still under way. */
  arrived?: boolean;
}

/** One block of the channel column: the ungrouped channels (`group` null) or one space group. */
export interface ChatSpaceSection {
  group: ChatSpaceGroup | null;
  channels: ChatChannelResponse[];
}

const byPosition = (a: { position: number }, b: { position: number }) => a.position - b.position;

/**
 * What is left of a pick on `pathname`: marked once the reader is on its path,
 * and null once they left it, so it does not come back when they return.
 * Before the navigation of the pick arrives, it stays as it is.
 */
export function settleChatSpaceChoice(choice: ChatSpaceChoice | null, pathname: string): ChatSpaceChoice | null {
  if (!choice) return null;
  if (choice.atPath === pathname) return choice.arrived ? choice : { ...choice, arrived: true };
  return choice.arrived ? null : choice;
}

/**
 * The space the channel column shows. A pick on the rail holds while the path
 * is the one it was made for and its space still exists. It holds on a direct
 * conversation's page too: a space without a channel to open is picked there
 * without leaving the page. Else a direct conversation's page shows the private
 * space, and a channel's page the channel's space; else the first space the
 * reader reads.
 */
export function activeChatSpaceId(
  pathname: string,
  channels: readonly ChatChannelResponse[],
  spaces: readonly ChatSpaceResponse[],
  choice: ChatSpaceChoice | null,
): string {
  const exists = (id: string) => spaces.some((space) => space.id === id);
  if (choice?.atPath === pathname && (choice.spaceId === CHAT_PRIVATE_SPACE || exists(choice.spaceId))) {
    return choice.spaceId;
  }
  if (pathname.startsWith(`${CHAT_DIRECT_PATH}/`)) return CHAT_PRIVATE_SPACE;
  const routeSpaceId = chatRouteChannel(pathname, channels)?.spaceId;
  if (routeSpaceId && exists(routeSpaceId)) return routeSpaceId;
  return (spaces.find((space) => space.member) ?? spaces[0])?.id ?? CHAT_PRIVATE_SPACE;
}

/**
 * A space's channels in the shared order: the ungrouped ones on top, then
 * each group by position. A channel whose group is not in the space's list
 * (a cache from before the group was deleted) shows on top.
 */
export function chatSpaceSections(
  space: ChatSpaceResponse,
  channels: readonly ChatChannelResponse[],
): ChatSpaceSection[] {
  const own = channels.filter((channel) => channel.spaceId === space.id).sort(byPosition);
  const groupIds = new Set(space.groups.map((group) => group.id));
  const ungrouped = own.filter((channel) => !channel.spaceGroupId || !groupIds.has(channel.spaceGroupId));
  const groups = [...space.groups]
    .sort(byPosition)
    .map((group) => ({ group, channels: own.filter((channel) => channel.spaceGroupId === group.id) }));
  return [{ group: null, channels: ungrouped }, ...groups];
}

/** The text channel a pick of the space opens: the first one in the shared order. */
export function firstChatSpaceChannel(
  space: ChatSpaceResponse,
  channels: readonly ChatChannelResponse[],
): ChatChannelResponse | undefined {
  return chatSpaceSections(space, channels)
    .flatMap((section) => section.channels)
    .find((channel) => channel.type === ChatChannelType.TEXT);
}

/**
 * The unread messages and mentions of a space's channels and of the reader's
 * threads in them, added up. A thread is matched by its channel, whose space
 * it shares.
 */
export function chatSpaceUnread(
  unread: ChatUnreadResponse | undefined,
  spaceId: string,
): { unread: number; mentions: number } {
  let total = 0;
  let mentions = 0;
  const own = (unread?.channels ?? []).filter((entry) => entry.spaceId === spaceId);
  const channelIds = new Set(own.map((entry) => entry.id));
  const threads = (unread?.threads ?? []).filter((thread) => channelIds.has(thread.channelId));
  for (const entry of [...own, ...threads]) {
    total += entry.unread;
    mentions += entry.mentionCount;
  }
  return { unread: total, mentions };
}

/** The saved closed groups; empty when none are saved or the value is not a list of ids. */
export function collapsedChatSpaceGroups(preferences: UserPreferences | null | undefined): string[] {
  const value = preferences?.[CHAT_COLLAPSED_SPACE_GROUPS_KEY];
  return Array.isArray(value) ? value.filter((id): id is string => typeof id === "string") : [];
}

/** The closed groups with one group closed or opened; the same list when it already is. */
export function withChatSpaceGroupClosed(collapsed: string[], groupId: string, close: boolean): string[] {
  if (collapsed.includes(groupId) === close) return collapsed;
  return close ? [...collapsed, groupId] : collapsed.filter((id) => id !== groupId);
}

/** The rail's label of a space: the first letters of its first two words, or the first two letters of its only word. */
export function chatSpaceInitials(name: string): string {
  const words = name.trim().split(/\s+/).filter(Boolean);
  if (words.length === 1) return Array.from(words[0] ?? "").slice(0, 2).join("").toLocaleUpperCase();
  return words
    .slice(0, 2)
    .map((word) => Array.from(word)[0] ?? "")
    .join("")
    .toLocaleUpperCase();
}
