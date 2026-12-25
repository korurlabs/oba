import {
  ChatChannelType,
  ChatDirectKind,
  ChatSystemEvent,
  type ChatChannelResponse,
  type ChatDirectConversationResponse,
  type ChatMessageResponse,
  type ChatUnreadResponse,
} from "../schemas";

// ── Names ───────────────────────────────────────────────────────────

/** First and last name, else the email; empty when the user has neither. */
export function chatUserName(
  user: { firstName?: string | null; lastName?: string | null; email?: string | null } | undefined,
): string {
  if (!user) return "";
  const name = [user.firstName, user.lastName]
    .filter((part): part is string => !!part && part.trim().length > 0)
    .join(" ")
    .trim();
  return name || user.email || "";
}

/** The other members of a conversation, longest-standing first. */
export function chatDirectOthers(conversation: ChatDirectConversationResponse, meId: string | undefined): string[] {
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
  conversation: ChatDirectConversationResponse,
  meId: string | undefined,
  labels: ChatDirectTitleLabels,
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
  unread: ChatUnreadResponse | undefined,
  channels: readonly ChatChannelResponse[] | undefined,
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
  you: string,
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
      return byMe ? { key: "groupCreatedByMe", values: {} } : { key: "groupCreated", values: { actor } };
    case ChatSystemEvent.MEMBERS_ADDED:
      return byMe ? { key: "membersAddedByMe", values: { names } } : { key: "membersAdded", values: { actor, names } };
    case ChatSystemEvent.MEMBER_REMOVED:
      return byMe
        ? { key: "memberRemovedByMe", values: { names } }
        : { key: "memberRemoved", values: { actor, names } };
    case ChatSystemEvent.MEMBER_LEFT:
      return byMe ? { key: "meLeft", values: {} } : { key: "memberLeft", values: { actor } };
    case ChatSystemEvent.GROUP_RENAMED:
      if (!message.content) {
        return byMe ? { key: "groupNameRemovedByMe", values: {} } : { key: "groupNameRemoved", values: { actor } };
      }
      return byMe
        ? { key: "groupRenamedByMe", values: { name: message.content } }
        : { key: "groupRenamed", values: { actor, name: message.content } };
    case ChatSystemEvent.OWNER_CHANGED:
      return includesMe ? { key: "meOwner", values: {} } : { key: "ownerChanged", values: { names } };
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
 * sees (an admin outside a private channel) is left out.
 */
export function chatForwardTargets(
  channels: readonly ChatChannelResponse[] | undefined,
  conversations: readonly ChatDirectConversationResponse[] | undefined,
  directTitle: (conversation: ChatDirectConversationResponse) => string,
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
    // A voice channel holds no messages, so nothing is forwarded there.
    if (channel.member && channel.type === ChatChannelType.TEXT) {
      targets.push({ id: channel.id, title: channel.name, kind: "channel" });
    }
  }
  return targets;
}

// ── Bubble position ─────────────────────────────────────────────────

export interface ChatPoint {
  x: number;
  y: number;
}

export interface ChatSize {
  width: number;
  height: number;
}

/** Space kept between the bubble or the panel and the window's edge. */
export const CHAT_BUBBLE_MARGIN = 16;

/**
 * Keeps the bubble's top-left corner inside the window with the margin, so a
 * drag past an edge, or a window made smaller, never loses it.
 */
export function clampChatBubble(position: ChatPoint, bubble: ChatSize, viewport: ChatSize): ChatPoint {
  const maxX = Math.max(CHAT_BUBBLE_MARGIN, viewport.width - bubble.width - CHAT_BUBBLE_MARGIN);
  const maxY = Math.max(CHAT_BUBBLE_MARGIN, viewport.height - bubble.height - CHAT_BUBBLE_MARGIN);
  return {
    x: Math.min(Math.max(position.x, CHAT_BUBBLE_MARGIN), maxX),
    y: Math.min(Math.max(position.y, CHAT_BUBBLE_MARGIN), maxY),
  };
}

/**
 * How much of the window's bottom the composer takes with one line of text and
 * a reply bar with a two-line quote, the room below it included.
 */
export const CHAT_COMPOSER_REPLY_HEIGHT = 138;

/** How far above the window's bottom edge the bubble starts. */
export const CHAT_BUBBLE_START_BOTTOM = CHAT_COMPOSER_REPLY_HEIGHT + CHAT_BUBBLE_MARGIN;

/**
 * Where the bubble starts: at the right, above the composer and its reply bar,
 * so it covers neither the button that sends nor the one that cancels a reply.
 */
export function defaultChatBubble(bubble: ChatSize, viewport: ChatSize): ChatPoint {
  const y = viewport.height - bubble.height - CHAT_BUBBLE_START_BOTTOM;
  return clampChatBubble({ x: viewport.width, y }, bubble, viewport);
}

/** The panel is never shorter than this above or below the bubble; with less room it opens beside it. */
export const CHAT_PANEL_MIN_HEIGHT = 320;

/**
 * Where and how big the panel opens from the bubble, never covering it: above
 * or below it, on the side with more room, its height cut to that room and
 * its edge aligned with the bubble's on the side with more horizontal room.
 * When neither above nor below leaves `CHAT_PANEL_MIN_HEIGHT`, it opens beside
 * the bubble instead, on the side with more room. Always inside the window.
 */
export function chatPanelPlacement(
  bubble: ChatPoint & ChatSize,
  panel: ChatSize,
  viewport: ChatSize,
): ChatPoint & ChatSize {
  const gap = 12;
  const width = Math.min(panel.width, viewport.width - 2 * CHAT_BUBBLE_MARGIN);
  const roomRight = viewport.width - (bubble.x + bubble.width);
  const roomLeft = bubble.x;
  const roomBelow = viewport.height - (bubble.y + bubble.height) - gap - CHAT_BUBBLE_MARGIN;
  const roomAbove = bubble.y - gap - CHAT_BUBBLE_MARGIN;
  const above = roomAbove >= roomBelow;
  const verticalRoom = above ? roomAbove : roomBelow;

  if (verticalRoom >= CHAT_PANEL_MIN_HEIGHT) {
    const height = Math.min(panel.height, verticalRoom);
    const x = roomLeft >= roomRight ? bubble.x + bubble.width - width : bubble.x;
    const y = above ? bubble.y - gap - height : bubble.y + bubble.height + gap;
    return { ...clampChatBubble({ x, y }, { width, height }, viewport), width, height };
  }

  const height = Math.min(panel.height, viewport.height - 2 * CHAT_BUBBLE_MARGIN);
  const x = roomLeft >= roomRight ? bubble.x - gap - width : bubble.x + bubble.width + gap;
  const y = bubble.y + bubble.height - height;
  return { ...clampChatBubble({ x, y }, { width, height }, viewport), width, height };
}

/** A press moves less than this before it counts as a drag; anything less is a click. */
export const CHAT_BUBBLE_DRAG_THRESHOLD = 4;

export function isChatBubbleDrag(start: ChatPoint, current: ChatPoint): boolean {
  return Math.hypot(current.x - start.x, current.y - start.y) >= CHAT_BUBBLE_DRAG_THRESHOLD;
}

/**
 * Where the bubble sits, kept relative to its nearest corner of the window:
 * how far from the left or right edge and from the top or bottom edge. A
 * bubble left at the top right stays at the top right of any window, of any
 * size, instead of keeping pixels that a smaller window would push it out of.
 */
export interface ChatBubbleAnchor {
  h: "left" | "right";
  /** Distance from that horizontal edge to the bubble. */
  dx: number;
  v: "top" | "bottom";
  /** Distance from that vertical edge to the bubble. */
  dy: number;
}

/** The anchor of a bubble at `point`: its nearest corner and its distance to that corner's edges. */
export function chatBubbleAnchor(point: ChatPoint, bubble: ChatSize, viewport: ChatSize): ChatBubbleAnchor {
  const right = point.x + bubble.width / 2 > viewport.width / 2;
  const bottom = point.y + bubble.height / 2 > viewport.height / 2;
  return {
    h: right ? "right" : "left",
    dx: Math.max(0, Math.round(right ? viewport.width - point.x - bubble.width : point.x)),
    v: bottom ? "bottom" : "top",
    dy: Math.max(0, Math.round(bottom ? viewport.height - point.y - bubble.height : point.y)),
  };
}

/** The bubble's top-left corner in this window for an anchor, kept inside the window. */
export function chatBubblePoint(anchor: ChatBubbleAnchor, bubble: ChatSize, viewport: ChatSize): ChatPoint {
  const x = anchor.h === "right" ? viewport.width - bubble.width - anchor.dx : anchor.dx;
  const y = anchor.v === "bottom" ? viewport.height - bubble.height - anchor.dy : anchor.dy;
  return clampChatBubble({ x, y }, bubble, viewport);
}

/** Reads a stored anchor; null for anything that is not one. */
export function parseChatBubbleAnchor(raw: string | null): ChatBubbleAnchor | null {
  if (!raw) return null;
  try {
    const value: unknown = JSON.parse(raw);
    if (typeof value !== "object" || value === null) return null;
    const { h, dx, v, dy } = value as Partial<ChatBubbleAnchor>;
    if ((h !== "left" && h !== "right") || (v !== "top" && v !== "bottom")) return null;
    if (typeof dx !== "number" || typeof dy !== "number" || !Number.isFinite(dx) || !Number.isFinite(dy)) {
      return null;
    }
    return { h, dx: Math.max(0, dx), v, dy: Math.max(0, dy) };
    // eslint-disable-next-line no-empty -- reason: a stored anchor that is not JSON is no anchor, so the bubble starts where it does on a first visit
  } catch {}
  return null;
}
