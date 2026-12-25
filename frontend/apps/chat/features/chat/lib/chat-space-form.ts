import {
  ChatChannelPurpose,
  type ChatChannelForm,
  type ChatChannelResponse,
  type ChatChannelUpdateRequest,
} from "../schemas";

/** The group choice of the channel dialog for "no group"; a select item cannot hold "". */
export const CHAT_NO_SPACE_GROUP = "none";

/**
 * The organization groups a space save assigns and unassigns: the server
 * adds assigned groups through one call and removes them one by one. Only
 * the admin's own changes since the dialog opened (`openedIds`) count, so a
 * group that someone else assigned or unassigned meanwhile stays as it is.
 */
export function chatSpaceGroupChanges(
  assignedIds: readonly string[],
  wantedIds: readonly string[],
  openedIds: readonly string[] = assignedIds,
): { add: string[]; remove: string[] } {
  const assigned = new Set(assignedIds);
  const wanted = new Set(wantedIds);
  const opened = new Set(openedIds);
  return {
    add: [...wanted].filter((id) => !assigned.has(id) && !opened.has(id)),
    remove: [...assigned].filter((id) => opened.has(id) && !wanted.has(id)),
  };
}

/** True while a live channel is in the space: the server refuses to delete it then (409). */
export function chatSpaceHasChannels(spaceId: string, channels: readonly ChatChannelResponse[]): boolean {
  return channels.some((channel) => channel.spaceId === spaceId);
}

/** The fields the channel dialog sends; no group and an empty topic are sent as null. */
export function chatChannelRequest(
  values: ChatChannelForm,
  channel: ChatChannelResponse | undefined,
): Omit<ChatChannelUpdateRequest, "version"> {
  const topic = values.topic.trim();
  return {
    name: values.name.trim(),
    purpose: channel?.purpose ?? ChatChannelPurpose.GENERAL,
    spaceId: values.spaceId,
    spaceGroupId: values.spaceGroupId === CHAT_NO_SPACE_GROUP ? null : values.spaceGroupId,
    topic: topic || null,
  };
}
