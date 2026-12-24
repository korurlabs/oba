import {
  ChatChannelPurpose,
  type ChatChannelForm,
  type ChatChannelResponse,
  type ChatChannelUpdateRequest,
} from "../schemas";

/** The group choice of the channel dialog for "no group"; a select item cannot hold "". */
export const CHAT_NO_SPACE_GROUP = "none";

/**
 * True when the channel dialog may offer "no group". An update with a null
 * group keeps the channel's group in its own space, so a grouped channel
 * leaves its group only by a move to another space (or by the layout).
 */
export function chatChannelCanUngroup(channel: ChatChannelResponse | undefined, spaceId: string): boolean {
  return !channel || !channel.spaceGroupId || channel.spaceId !== spaceId;
}

/** The request of the channel dialog; no group and an empty topic are sent as null. */
export function chatChannelRequest(
  values: ChatChannelForm,
  channel: ChatChannelResponse | undefined,
): ChatChannelUpdateRequest {
  const topic = values.topic.trim();
  return {
    name: values.name.trim(),
    purpose: channel?.purpose ?? ChatChannelPurpose.GENERAL,
    spaceId: values.spaceId,
    spaceGroupId: values.spaceGroupId === CHAT_NO_SPACE_GROUP ? null : values.spaceGroupId,
    topic: topic || null,
  };
}
