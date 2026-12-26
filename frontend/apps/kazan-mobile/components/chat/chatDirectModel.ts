import {
  ChatDirectKind,
  ChatSystemEvent,
  type ChatChannelResponse,
  type ChatDirectConversation,
  type ChatMessageResponse,
  type ChatUnread,
} from "@/lib/schemas/chat";

// ── Names ───────────────────────────────────────────────────────────

/** First and last name, else the email; empty when the user has neither. */
export function chatUserName(
  user: { firstName?: string | null; lastName?: string | null; email?: string | null } | undefined
): string {
  if (!user) return "";
  const name = [user.firstName, user.lastName]
    .filter((part): part is string => !!part && part.trim().length > 0)
    .join(" ")
    .trim();
  return name || user.email || "";
}

/** The other members of a conversation, longest-standing first. */
export function chatDirectOthers(
  conversation: ChatDirectConversation,
  meId: string | undefined
): string[] {
  return conversation.memberIds.filter((id) => id !== meId);
}

export interface ChatDirectTitleLabels {
  unknownMember: string;
  /** "{names} +{count}" for a group named after more members than it shows. */
  more: (names: string, count: number) => string;
  /** A group with nobody else in it. */
  emptyGroup: string;
}

/** How many members a group without a name is called after; the rest is "+N". */
const GROUP_TITLE_NAMES = 2;

/**
 * The title of a conversation: the other person of a direct message, the name
 * of a group, or for a group without one its first other members ("Ayşe,
 * Mert +2").
 */
export function chatDirectTitle(
  conversation: ChatDirectConversation,
  meId: string | undefined,
  labels: ChatDirectTitleLabels
): string {
  const others = chatDirectOthers(conversation, meId);
  const nameOf = (id: string) => chatUserName(conversation.users[id]) || labels.unknownMember;
  if (conversation.kind === ChatDirectKind.ONE_TO_ONE) {
    return others[0] ? nameOf(others[0]) : labels.unknownMember;
  }
  if (conversation.name) return conversation.name;
  if (others.length === 0) return labels.emptyGroup;
  const shown = others.slice(0, GROUP_TITLE_NAMES).map(nameOf).join(", ");
  const rest = others.length - GROUP_TITLE_NAMES;
  return rest > 0 ? labels.more(shown, rest) : shown;
}

// ── Unread ──────────────────────────────────────────────────────────

export interface ChatDirectUnread {
  /** Unread messages per conversation, only those above zero. */
  byId: ReadonlyMap<string, number>;
  /** Every direct conversation's unread messages added up; the bubble's badge. */
  total: number;
}

const NO_DIRECT_UNREAD: ChatDirectUnread = { byId: new Map(), total: 0 };

/**
 * The unread messages of the reader's direct conversations. The counts hold
 * every channel the reader reads, direct conversations included, and the
 * channel list never holds a direct conversation, so the readable channels
 * missing from the list are the direct ones. Nothing is counted until both
 * are loaded, so a channel is never taken for a direct message meanwhile.
 */
export function chatDirectUnread(
  unread: ChatUnread | undefined,
  channels: readonly ChatChannelResponse[] | undefined
): ChatDirectUnread {
  if (!unread || !channels) return NO_DIRECT_UNREAD;
  const listed = new Set(channels.map((channel) => channel.id));
  const byId = new Map<string, number>();
  let total = 0;
  for (const entry of unread.channels) {
    if (listed.has(entry.id) || entry.unread <= 0) continue;
    byId.set(entry.id, entry.unread);
    total += entry.unread;
  }
  return { byId, total };
}

// ── System messages ─────────────────────────────────────────────────

/** A system message in words, as a translation key and its values; the caller translates. */
export interface ChatSystemText {
  key:
    | "groupCreated"
    | "groupCreatedByMe"
    | "membersAdded"
    | "membersAddedByMe"
    | "memberRemoved"
    | "memberRemovedByMe"
    | "memberLeft"
    | "meLeft"
    | "groupRenamed"
    | "groupRenamedByMe"
    | "groupNameRemoved"
    | "groupNameRemovedByMe"
    | "ownerChanged"
    | "meOwner";
  values: Record<string, string>;
}

/**
 * The words of a system message of a group: who did it (a key of its own
 * when the reader did) and whom it was about, by the names the message
 * carries, the reader first as `you`. Null for any other message.
 */
export function chatSystemText(
  message: ChatMessageResponse,
  meId: string | undefined,
  unknownMember: string,
  you: string
): ChatSystemText | null {
  if (!message.systemEvent) return null;
  const byMe = !!meId && message.author?.userId === meId;
  const actor = chatUserName(message.author ?? undefined) || unknownMember;
  const people = message.systemUserIds
    .map((id) => (id === meId ? null : chatUserName(message.users[id]) || unknownMember))
    .filter((name): name is string => name !== null);
  const includesMe = !!meId && message.systemUserIds.includes(meId);
  const names = [...(includesMe ? [you] : []), ...people].join(", ");
  switch (message.systemEvent) {
    case ChatSystemEvent.GROUP_CREATED:
      return byMe
        ? { key: "groupCreatedByMe", values: {} }
        : { key: "groupCreated", values: { actor } };
    case ChatSystemEvent.MEMBERS_ADDED:
      return byMe
        ? { key: "membersAddedByMe", values: { names } }
        : { key: "membersAdded", values: { actor, names } };
    case ChatSystemEvent.MEMBER_REMOVED:
      return byMe
        ? { key: "memberRemovedByMe", values: { names } }
        : { key: "memberRemoved", values: { actor, names } };
    case ChatSystemEvent.MEMBER_LEFT:
      return byMe ? { key: "meLeft", values: {} } : { key: "memberLeft", values: { actor } };
    case ChatSystemEvent.GROUP_RENAMED:
      if (!message.content) {
        return byMe
          ? { key: "groupNameRemovedByMe", values: {} }
          : { key: "groupNameRemoved", values: { actor } };
      }
      return byMe
        ? { key: "groupRenamedByMe", values: { name: message.content } }
        : { key: "groupRenamed", values: { actor, name: message.content } };
    case ChatSystemEvent.OWNER_CHANGED:
      return includesMe
        ? { key: "meOwner", values: {} }
        : { key: "ownerChanged", values: { names } };
  }
}

// ── Forward targets ─────────────────────────────────────────────────

export interface ChatForwardTarget {
  id: string;
  title: string;
  kind: "channel" | "direct" | "group";
}

/**
 * Where a message can be forwarded: the channels the reader is in, then the
 * reader's direct conversations, most recent first. A channel the reader only
 * sees (an owner or admin who does not belong to it) is left out.
 */
export function chatForwardTargets(
  channels: readonly ChatChannelResponse[] | undefined,
  conversations: readonly ChatDirectConversation[] | undefined,
  directTitle: (conversation: ChatDirectConversation) => string
): ChatForwardTarget[] {
  const targets: ChatForwardTarget[] = [];
  for (const conversation of conversations ?? []) {
    targets.push({
      id: conversation.id,
      title: directTitle(conversation),
      kind: conversation.kind === ChatDirectKind.GROUP ? "group" : "direct",
    });
  }
  for (const channel of channels ?? []) {
    if (channel.member) targets.push({ id: channel.id, title: channel.name, kind: "channel" });
  }
  return targets;
}

/** The translation key of a system message's words in the app's flat key set. */
export function chatSystemKey(
  text: ChatSystemText
): `chatSystem${Capitalize<ChatSystemText["key"]>}` {
  return `chatSystem${text.key.charAt(0).toUpperCase()}${text.key.slice(1)}` as `chatSystem${Capitalize<
    ChatSystemText["key"]
  >}`;
}
