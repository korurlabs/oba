import { chatCanModerate } from "@/components/chat/chatMessageActions";
import type { TranslationKey } from "@/i18n";
import {
  CHAT_CHANNEL_NAME_MAX,
  CHAT_ERROR_CODES,
  ChatChannelPurpose,
  type ChatChannelResponse,
  type ChatChannelUpdateRequest,
} from "@/lib/schemas/chat";

/*
 * The channel menu and the channel change rules that need no React. They are
 * the web app's rules: owners and admins of the organization create, change
 * and delete channels. The server enforces the same.
 */

/** Every action of the channel menu, in the order it lists them. */
export type ChatChannelMenuActionId = "members" | "pins" | "create" | "change" | "delete";

const MENU_ORDER: readonly ChatChannelMenuActionId[] = [
  "members",
  "pins",
  "create",
  "change",
  "delete",
];

/** True for a reader of the channel's space, and for an owner or admin, who reads every space. */
export function chatChannelReadable(channel: { member: boolean }, role: string | null): boolean {
  return channel.member || chatCanModerate(role);
}

/**
 * The channel menu for a reader with the organization `role` (null while the
 * profile loads, which offers nothing role-gated). Members and pins read the
 * channel, so they need a reader of it; New channel, Change channel and
 * Delete channel are for owners and admins.
 */
export function chatChannelMenuActions(
  channel: Pick<ChatChannelResponse, "member">,
  role: string | null
): ChatChannelMenuActionId[] {
  const canManage: boolean = chatCanModerate(role);
  const readable: boolean = chatChannelReadable(channel, role);
  const allowed: Record<ChatChannelMenuActionId, boolean> = {
    members: readable,
    pins: readable,
    create: canManage,
    change: canManage,
    delete: canManage,
  };
  return MENU_ORDER.filter((id) => allowed[id]);
}

/**
 * The channel menu's rows that manage the channel, in its order: the menu
 * without Members and Pinned, which the daily updates and pull requests
 * screens list among their own rows.
 */
export function chatChannelManageActions(
  channel: Pick<ChatChannelResponse, "member">,
  role: string | null
): ChatChannelMenuActionId[] {
  return chatChannelMenuActions(channel, role).filter((id) => id !== "members" && id !== "pins");
}

/** The reader's own delete of a channel, as the screen that sent it tracks it. */
export interface ChatChannelRemovalState {
  /** The channel whose delete was sent and has not failed; null when none is. */
  removingId: string | null;
  /** The delete of the shown channel succeeded, and the screen is closing. */
  leaving: boolean;
}

/**
 * True when a "not found" for the shown channel is the reader's own doing:
 * its delete is on the way or done. A realtime refresh can answer
 * before the request does, and that answer names no loss.
 */
export function chatChannelGoneExpected(
  state: ChatChannelRemovalState,
  shownChannelId: string
): boolean {
  return state.leaving || (state.removingId !== null && state.removingId === shownChannelId);
}

/**
 * True when the screen shows only its header: it is closing, or the channel
 * list already shows the reader's delete (the channel gone) while the
 * request is still on the way. The not-found state is for a loss the reader
 * did not cause.
 */
export function chatChannelContentHidden(
  state: ChatChannelRemovalState,
  shownChannelId: string,
  channel: Pick<ChatChannelResponse, "id"> | undefined
): boolean {
  if (state.leaving) return true;
  return chatChannelGoneExpected(state, shownChannelId) && !channel;
}

/**
 * The text of the delete confirmation: a channel that receives the daily
 * updates or the pull requests says those stop reaching the chat.
 */
export function chatChannelDeleteMessageKey(purpose: ChatChannelPurpose): TranslationKey {
  switch (purpose) {
    case ChatChannelPurpose.DAILY_UPDATES:
      return "chatChannelDeleteBodyDailyUpdates";
    case ChatChannelPurpose.PULL_REQUESTS:
      return "chatChannelDeleteBodyPullRequests";
    default:
      return "chatChannelDeleteBody";
  }
}

/** The values of the channel form. */
export interface ChatChannelDraft {
  name: string;
  purpose: ChatChannelPurpose;
  /** The space of a general channel; null lets the server pick the organization's first space. */
  spaceId: string | null;
  /** The group inside the space; null lists the channel above the groups. */
  spaceGroupId: string | null;
}

/** The change form of a channel starts from its current values. */
export function chatChannelUpdateDraft(
  channel: Pick<ChatChannelResponse, "name" | "purpose" | "spaceId" | "spaceGroupId">
): ChatChannelDraft {
  return {
    name: channel.name,
    purpose: channel.purpose,
    spaceId: channel.spaceId ?? null,
    spaceGroupId: channel.spaceGroupId ?? null,
  };
}

/**
 * The purposes the sheet offers. A new channel may take any of them. A change
 * keeps a channel on its side of the line the server draws: a General
 * channel stays General, and a purpose channel may only swap to the other
 * purpose, because a General channel lives in a space and a purpose channel
 * does not.
 */
export function chatChannelPurposeChoices(channel?: ChatChannelResponse): ChatChannelPurpose[] {
  if (!channel) {
    return [
      ChatChannelPurpose.GENERAL,
      ChatChannelPurpose.DAILY_UPDATES,
      ChatChannelPurpose.PULL_REQUESTS,
    ];
  }
  if (channel.purpose === ChatChannelPurpose.GENERAL) return [ChatChannelPurpose.GENERAL];
  return [ChatChannelPurpose.DAILY_UPDATES, ChatChannelPurpose.PULL_REQUESTS];
}

/** True when the draft can be saved: a name of 1 to 80 characters after trimming. */
export function chatChannelUpdateValid(draft: ChatChannelDraft): boolean {
  const name: string = draft.name.trim();
  return name.length > 0 && name.length <= CHAT_CHANNEL_NAME_MAX;
}

/** True when saving the draft would change the channel: it differs from the values the sheet opened with. */
export function chatChannelUpdateChanged(
  initial: ChatChannelDraft,
  draft: ChatChannelDraft
): boolean {
  return (
    draft.name.trim() !== initial.name.trim() ||
    draft.purpose !== initial.purpose ||
    draft.spaceId !== initial.spaceId ||
    draft.spaceGroupId !== initial.spaceGroupId
  );
}

/**
 * The update a change sends: the trimmed name and the purpose. A general
 * channel also sends its space and group. The topic, which only the web
 * edits, goes back unchanged: the update is a full one, and a missing topic
 * would clear it. `channel` is the channel as the sheet opened with it, so
 * its version covers the values the reader saw.
 */
export function chatChannelUpdateRequest(
  channel: Pick<ChatChannelResponse, "topic" | "version">,
  draft: ChatChannelDraft
): ChatChannelUpdateRequest {
  const general: boolean = draft.purpose === ChatChannelPurpose.GENERAL;
  return {
    name: draft.name.trim(),
    purpose: draft.purpose,
    spaceId: general ? draft.spaceId : null,
    spaceGroupId: general ? draft.spaceGroupId : null,
    topic: channel.topic ?? null,
    version: channel.version,
  };
}

/**
 * The text of each channel write refusal that the app explains in the
 * reader's language, the same set the web app explains next to its forms.
 * Any other code is shown with the server's message.
 */
const CHANNEL_ERROR_KEYS: Readonly<Record<string, TranslationKey>> = {
  [CHAT_ERROR_CODES.channelPurposeTaken]: "chatChannelErrorPurposeTaken",
  [CHAT_ERROR_CODES.channelOutdated]: "chatChannelErrorOutdated",
  [CHAT_ERROR_CODES.mentionNotMember]: "chatChannelErrorMemberNotActive",
  [CHAT_ERROR_CODES.channelNotFound]: "chatChannelErrorNotFound",
  [CHAT_ERROR_CODES.organizationRoleRefused]: "chatChannelErrorNotAllowed",
  [CHAT_ERROR_CODES.memberWithoutChatAccess]: "chatChannelErrorNoChatAccess",
};

/** The text key of a refused channel write, or null for a code shown with the server's message. */
export function chatChannelErrorKey(code: string | undefined): TranslationKey | null {
  return code !== undefined ? (CHANNEL_ERROR_KEYS[code] ?? null) : null;
}
