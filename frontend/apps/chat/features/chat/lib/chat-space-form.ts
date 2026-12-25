import {
  ChatChannelPurpose,
  type ChatChannelForm,
  type ChatChannelResponse,
  type ChatChannelUpdateRequest,
} from "../schemas";

/** The group choice of the channel dialog for "no group"; a select item cannot hold "". */
export const CHAT_NO_SPACE_GROUP = "none";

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
