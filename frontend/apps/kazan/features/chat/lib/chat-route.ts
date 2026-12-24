/**
 * Paths of the chat pages and the choice of the channel a chat URL opens.
 *
 * Kazan shows the one channel of each non-GENERAL purpose an organization
 * holds, at the fixed `/daily-updates` and `/pull-requests`. A GENERAL
 * channel lives in the Chat app at `/chats/<channel slug>`; Kazan's proxy
 * sends that path there, so a link to it from a message still opens it.
 * URLs carry no organization: a channel resolves among the channels of the
 * session's default organization, the organization every chat request goes
 * to.
 */
import { ChatChannelPurpose, type ChatChannelResponse } from "../schemas";

/** The GENERAL channels, served by the Chat app. */
export const CHATS_PATH = "/chats";
/** The daily updates channel. */
export const DAILY_UPDATES_PATH = "/daily-updates";
/** The pull requests channel. */
export const PULL_REQUESTS_PATH = "/pull-requests";

/**
 * The query parameter that named the open channel by ID before channels had
 * slugs. Old links in notifications, bookmarks and message text still carry
 * it; the Chat app turns it into the channel's URL.
 */
export const LEGACY_CHANNEL_ID_PARAM = "channelId";

/** The URL of a channel: its fixed path for the daily updates and pull requests channels, else its slug. */
export function chatChannelPath(channel: Pick<ChatChannelResponse, "slug" | "purpose">): string {
  switch (channel.purpose) {
    case ChatChannelPurpose.DAILY_UPDATES:
      return DAILY_UPDATES_PATH;
    case ChatChannelPurpose.PULL_REQUESTS:
      return PULL_REQUESTS_PATH;
    default:
      return `${CHATS_PATH}/${encodeURIComponent(channel.slug)}`;
  }
}

/**
 * The channel a chat path names, among `channels`: the one channel of its
 * purpose on `/daily-updates` and `/pull-requests`. Undefined on any other
 * path. The channel found may be one the reader cannot read (`member` false).
 */
export function chatRouteChannel(
  pathname: string,
  channels: readonly ChatChannelResponse[],
): ChatChannelResponse | undefined {
  if (pathname === DAILY_UPDATES_PATH) {
    return channels.find((channel) => channel.purpose === ChatChannelPurpose.DAILY_UPDATES);
  }
  if (pathname === PULL_REQUESTS_PATH) {
    return channels.find((channel) => channel.purpose === ChatChannelPurpose.PULL_REQUESTS);
  }
  return undefined;
}
