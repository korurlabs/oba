/**
 * Layout editing of a space: the order of its ungrouped channels, its groups
 * and the channels in each group, as OWNER and ADMIN drag them. The server
 * takes the whole layout in one call and refuses a stale one, so a move
 * always produces a complete layout from the one on screen.
 *
 * Not marked "use client", so tests can call it anywhere.
 */
import { arrayMove } from "@dnd-kit/sortable";
import type { ChatChannelResponse, ChatSpaceLayoutRequest, ChatSpaceResponse } from "../schemas";
import { chatSpaceSections } from "./chat-space";

/** The drop target of the ungrouped channels on top of the space. */
export const CHAT_LAYOUT_TOP = "top";

const GROUP_PREFIX = "group:";

/** The drag id of a space group; channel ids are used as they are. */
export function chatLayoutGroupId(spaceGroupId: string): string {
  return `${GROUP_PREFIX}${spaceGroupId}`;
}

function spaceGroupIdOf(dragId: string): string | null {
  return dragId.startsWith(GROUP_PREFIX) ? dragId.slice(GROUP_PREFIX.length) : null;
}

/** The layout the channel column shows now. */
export function chatSpaceLayout(
  space: ChatSpaceResponse,
  channels: readonly ChatChannelResponse[],
): ChatSpaceLayoutRequest {
  const sections = chatSpaceSections(space, channels);
  const ids = (list: ChatChannelResponse[]) => list.map((channel) => channel.id);
  return {
    channelIds: ids(sections[0]?.channels ?? []),
    groups: sections.flatMap(({ group, channels: list }) =>
      group ? [{ spaceGroupId: group.id, channelIds: ids(list) }] : [],
    ),
  };
}

/**
 * The layout after dropping `activeId` on `overId`. A group dropped on
 * another group, or on a channel in it, takes that group's place. A channel
 * dropped on a channel takes its place, in its group or on top; dropped on a
 * group heading or on the top area it goes last there. Null when nothing
 * moves or an id is unknown.
 */
export function moveInChatSpaceLayout(
  layout: ChatSpaceLayoutRequest,
  activeId: string,
  overId: string,
): ChatSpaceLayoutRequest | null {
  if (activeId === overId) return null;
  const lists = [layout.channelIds, ...layout.groups.map((group) => group.channelIds)];
  const groupIndex = (id: string) => layout.groups.findIndex((group) => group.spaceGroupId === spaceGroupIdOf(id));
  // 0 is the top list, 1 + n the n-th group's.
  const listOf = (id: string) => {
    if (id === CHAT_LAYOUT_TOP) return 0;
    if (spaceGroupIdOf(id)) return groupIndex(id) + 1 || -1;
    return lists.findIndex((list) => list.includes(id));
  };

  if (spaceGroupIdOf(activeId)) {
    const from = groupIndex(activeId);
    const to = listOf(overId) - 1;
    if (from < 0 || to < 0 || from === to) return null;
    return { channelIds: layout.channelIds, groups: arrayMove(layout.groups, from, to) };
  }

  const fromList = listOf(activeId);
  const toList = listOf(overId);
  if (fromList < 0 || toList < 0) return null;
  const next = lists.map((list) => [...list]);
  const source = next[fromList];
  const target = next[toList];
  if (!source || !target) return null;
  const overIndex = target.indexOf(overId);
  if (fromList === toList) {
    if (overIndex < 0) return null;
    next[toList] = arrayMove(source, source.indexOf(activeId), overIndex);
  } else {
    source.splice(source.indexOf(activeId), 1);
    target.splice(overIndex < 0 ? target.length : overIndex, 0, activeId);
  }
  return {
    channelIds: next[0] ?? [],
    groups: layout.groups.map((group, index) => ({ ...group, channelIds: next[index + 1] ?? [] })),
  };
}

/**
 * The space and channels with a layout applied: groups and channels get the
 * positions and groups the layout gives them. Shows a move at once, while
 * the server saves it.
 */
export function applyChatSpaceLayout(
  space: ChatSpaceResponse,
  channels: readonly ChatChannelResponse[],
  layout: ChatSpaceLayoutRequest,
): { space: ChatSpaceResponse; channels: ChatChannelResponse[] } {
  const placed = new Map<string, { spaceGroupId: string | null; position: number }>();
  layout.channelIds.forEach((id, position) => placed.set(id, { spaceGroupId: null, position }));
  for (const group of layout.groups) {
    group.channelIds.forEach((id, position) => placed.set(id, { spaceGroupId: group.spaceGroupId, position }));
  }
  const groupPosition = new Map(layout.groups.map((group, position) => [group.spaceGroupId, position]));
  return {
    space: {
      ...space,
      groups: space.groups.map((group) => ({ ...group, position: groupPosition.get(group.id) ?? group.position })),
    },
    channels: channels.map((channel) => {
      const place = placed.get(channel.id);
      return place && channel.spaceId === space.id ? { ...channel, ...place } : channel;
    }),
  };
}
