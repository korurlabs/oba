import { describe, expect, it } from "bun:test";
import type {
  ChatChannelResponse,
  ChatDirectConversationResponse,
  ChatMessageResponse,
  ChatUnreadResponse,
} from "../schemas";
import {
  chatDirectTitle,
  chatDirectUnread,
  chatForwardTargets,
  chatPanelPlacement,
  chatSystemText,
  clampChatBubble,
  defaultChatBubble,
  chatBubbleAnchor,
  chatBubblePoint,
  isChatBubbleDrag,
  parseChatBubbleAnchor,
} from "./chat-direct";

const ME = "me";
const user = (userId: string, firstName: string | null, email: string | null = null) => ({
  userId,
  firstName,
  lastName: null,
  email,
  member: true,
});

function conversation(overrides: Partial<ChatDirectConversationResponse>): ChatDirectConversationResponse {
  return {
    id: "c1",
    kind: "ONE_TO_ONE",
    name: null,
    ownerId: null,
    memberIds: [ME, "ada"],
    users: { [ME]: user(ME, "Me"), ada: user("ada", "Ada"), alan: user("alan", "Alan"), grace: user("grace", "Grace") },
    lastMessage: null,
    lastActivityAt: "2026-12-01T09:00:00Z",
    createdAt: "2026-12-01T08:00:00Z",
    ...overrides,
  };
}

const labels = {
  unknownMember: "unknown member",
  more: (names: string, count: number) => `${names} +${count}`,
  emptyGroup: "Empty group",
};

describe("chatDirectTitle", () => {
  it("names a direct message after the other person", () => {
    expect(chatDirectTitle(conversation({}), ME, labels)).toBe("Ada");
  });

  it("uses a group's name", () => {
    expect(chatDirectTitle(conversation({ kind: "GROUP", name: "Release crew" }), ME, labels)).toBe("Release crew");
  });

  it("names a group without a name after its first other members", () => {
    const group = conversation({ kind: "GROUP", memberIds: [ME, "ada", "alan", "grace"] });
    expect(chatDirectTitle(group, ME, labels)).toBe("Ada, Alan +1");
  });

  it("falls back to the email, then to an unknown member", () => {
    const withEmail = conversation({ users: { ada: user("ada", null, "ada@example.com") } });
    expect(chatDirectTitle(withEmail, ME, labels)).toBe("ada@example.com");
    expect(chatDirectTitle(conversation({ users: {} }), ME, labels)).toBe("unknown member");
  });
});

describe("chatDirectUnread", () => {
  const channels = [{ id: "general" }] as ChatChannelResponse[];
  const unread = {
    channels: [
      { id: "general", channelId: "general", unread: 4, mentionCount: 0, lastReadMessageId: null, lastReadAt: null },
      { id: "dm", channelId: "dm", unread: 2, mentionCount: 2, lastReadMessageId: null, lastReadAt: null },
      { id: "read", channelId: "read", unread: 0, mentionCount: 0, lastReadMessageId: null, lastReadAt: null },
    ],
    threads: [],
    total: 6,
    mentionTotal: 2,
  } as ChatUnreadResponse;

  it("counts the readable channels missing from the channel list", () => {
    const result = chatDirectUnread(unread, channels);
    expect(result.total).toBe(2);
    expect([...result.byId]).toEqual([["dm", 2]]);
  });

  it("counts nothing until the channel list is loaded", () => {
    expect(chatDirectUnread(unread, undefined).total).toBe(0);
  });
});

describe("chatSystemText", () => {
  const message = (overrides: Partial<ChatMessageResponse>) =>
    ({
      author: { userId: "ada", firstName: "Ada", lastName: null, email: null },
      content: "",
      systemEvent: "MEMBERS_ADDED",
      systemUserIds: ["alan", ME],
      users: { alan: user("alan", "Alan") },
      ...overrides,
    }) as unknown as ChatMessageResponse;

  it("names the actor and the people, the reader as you first", () => {
    expect(chatSystemText(message({}), ME, "unknown", "you")).toEqual({
      key: "membersAdded",
      values: { actor: "Ada", names: "you, Alan" },
    });
  });

  it("speaks to the reader who made the change", () => {
    expect(chatSystemText(message({ systemUserIds: ["alan"] }), "ada", "unknown", "you")?.key).toBe("membersAddedByMe");
  });

  it("tells the reader they own the group now", () => {
    expect(chatSystemText(message({ systemEvent: "OWNER_CHANGED", systemUserIds: [ME] }), ME, "?", "you")?.key).toBe(
      "meOwner",
    );
  });

  it("reads a rename without a name as removing it", () => {
    expect(chatSystemText(message({ systemEvent: "GROUP_RENAMED", content: "" }), ME, "?", "you")?.key).toBe(
      "groupNameRemoved",
    );
  });

  it("is null for a message a person wrote", () => {
    expect(chatSystemText(message({ systemEvent: null }), ME, "?", "you")).toBeNull();
  });
});

describe("chatForwardTargets", () => {
  it("lists the reader's conversations, then every text channel, also of a space an admin is not on", () => {
    const channels = [
      { id: "general", name: "general", type: "TEXT", member: true },
      { id: "oversight", name: "oversight", type: "TEXT", member: false },
      { id: "lounge", name: "lounge", type: "VOICE", member: true },
    ] as ChatChannelResponse[];
    const targets = chatForwardTargets(channels, [conversation({ kind: "GROUP", id: "g" })], () => "Crew");
    expect(targets).toEqual([
      { id: "g", title: "Crew", kind: "group" },
      { id: "general", title: "general", kind: "channel" },
      { id: "oversight", title: "oversight", kind: "channel" },
    ]);
  });
});

describe("bubble position", () => {
  const bubble = { width: 56, height: 56 };
  const viewport = { width: 1200, height: 800 };

  it("starts at the right, above the composer and its reply bar", () => {
    const start = defaultChatBubble(bubble, viewport);
    expect(start).toEqual({ x: 1128, y: 590 });
    // The reply bar's top edge, measured in the page: 137 pixels above the bottom.
    expect(start.y + bubble.height).toBeLessThanOrEqual(viewport.height - 137);
  });

  it("starts above the composer again after the window changes size", () => {
    const anchor = chatBubbleAnchor(defaultChatBubble(bubble, viewport), bubble, viewport);
    expect(chatBubblePoint(anchor, bubble, { width: 900, height: 700 })).toEqual({ x: 828, y: 490 });
  });

  it("starts inside a window that is too low for the composer and the bubble", () => {
    expect(defaultChatBubble(bubble, { width: 400, height: 120 })).toEqual({ x: 328, y: 16 });
  });

  it("keeps a drag past an edge inside the window", () => {
    expect(clampChatBubble({ x: -40, y: 5000 }, bubble, viewport)).toEqual({ x: 16, y: 728 });
  });

  it("opens the panel above and to the left from the bottom-right corner", () => {
    const panel = { width: 380, height: 560 };
    expect(chatPanelPlacement({ x: 1128, y: 728, ...bubble }, panel, viewport)).toEqual({
      x: 804,
      y: 156,
      width: 380,
      height: 560,
    });
  });

  it("opens the panel below and to the right from the top-left corner", () => {
    const panel = { width: 380, height: 560 };
    expect(chatPanelPlacement({ x: 16, y: 16, ...bubble }, panel, viewport)).toEqual({
      x: 16,
      y: 84,
      width: 380,
      height: 560,
    });
  });

  it("cuts the panel to the room above, so it never covers the bubble", () => {
    const panel = { width: 380, height: 560 };
    const placed = chatPanelPlacement({ x: 1100, y: 500, ...bubble }, panel, viewport);
    expect(placed).toEqual({ x: 776, y: 16, width: 380, height: 472 });
    expect(placed.y + placed.height).toBeLessThanOrEqual(500);
  });

  it("opens beside the bubble when neither above nor below has room", () => {
    const short = { width: 1200, height: 600 };
    const placed = chatPanelPlacement({ x: 1100, y: 280, ...bubble }, { width: 380, height: 560 }, short);
    expect(placed.x + placed.width).toBeLessThanOrEqual(1100);
    expect(placed.height).toBe(560);
  });

  it("tells a click from a drag", () => {
    expect(isChatBubbleDrag({ x: 0, y: 0 }, { x: 2, y: 2 })).toBe(false);
    expect(isChatBubbleDrag({ x: 0, y: 0 }, { x: 4, y: 0 })).toBe(true);
  });

  it("keeps a bubble left at the top right at the top right of a smaller window", () => {
    const anchor = chatBubbleAnchor({ x: 1124, y: 70 }, bubble, viewport);
    expect(anchor).toEqual({ h: "right", dx: 20, v: "top", dy: 70 });
    expect(chatBubblePoint(anchor, bubble, { width: 800, height: 500 })).toEqual({ x: 724, y: 70 });
  });

  it("keeps a bubble at the bottom left at the bottom left", () => {
    const anchor = chatBubbleAnchor({ x: 30, y: 700 }, bubble, viewport);
    expect(anchor).toEqual({ h: "left", dx: 30, v: "bottom", dy: 44 });
    expect(chatBubblePoint(anchor, bubble, { width: 1600, height: 1000 })).toEqual({ x: 30, y: 900 });
  });

  it("keeps an anchor too far for a small window inside it", () => {
    const point = chatBubblePoint({ h: "left", dx: 2000, v: "top", dy: 2000 }, bubble, { width: 400, height: 300 });
    expect(point).toEqual({ x: 328, y: 228 });
  });

  it("reads only a stored anchor", () => {
    expect(parseChatBubbleAnchor('{"h":"right","dx":20,"v":"top","dy":70}')).toEqual({
      h: "right",
      dx: 20,
      v: "top",
      dy: 70,
    });
    expect(parseChatBubbleAnchor('{"x":10,"y":20}')).toBeNull();
    expect(parseChatBubbleAnchor("not json")).toBeNull();
    expect(parseChatBubbleAnchor(null)).toBeNull();
  });
});
