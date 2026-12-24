import { describe, expect, it } from "bun:test";
import type { ChatChannelResponse, ChatSpaceResponse, ChatUnreadResponse } from "../schemas";
import {
  activeChatSpaceId,
  CHAT_PRIVATE_SPACE,
  chatSpaceInitials,
  chatSpaceSections,
  chatSpaceUnread,
  collapsedChatSpaceGroups,
  firstChatSpaceChannel,
  toggleChatSpaceGroup,
} from "./chat-space";

function space(id: string, overrides: Partial<ChatSpaceResponse> = {}): ChatSpaceResponse {
  return {
    id,
    name: id,
    position: 0,
    member: true,
    memberCount: 2,
    groups: [],
    organizationGroups: [],
    memberIds: [],
    createdAt: "2026-12-22T00:00:00Z",
    ...overrides,
  };
}

function channel(id: string, overrides: Partial<ChatChannelResponse> = {}): ChatChannelResponse {
  return {
    id,
    name: id,
    slug: id,
    type: "TEXT",
    purpose: "GENERAL",
    visibility: "PUBLIC",
    member: true,
    memberCount: 2,
    spaceId: "s1",
    spaceGroupId: null,
    position: 0,
    topic: null,
    createdAt: "2026-12-22T00:00:00Z",
    ...overrides,
  };
}

describe("activeChatSpaceId", () => {
  const spaces = [space("s1", { member: false }), space("s2")];
  const channels = [channel("general", { spaceId: "s2" })];

  it("shows the private space on a direct conversation's page", () => {
    expect(activeChatSpaceId("/direct/d1", channels, spaces, { spaceId: "s1", atPath: "/direct/d1" })).toBe(
      CHAT_PRIVATE_SPACE,
    );
  });

  it("keeps a rail pick while the path is the one it was made for", () => {
    expect(activeChatSpaceId("/chats/general", channels, spaces, { spaceId: "s1", atPath: "/chats/general" })).toBe(
      "s1",
    );
  });

  it("follows the open channel once the path moved on", () => {
    expect(activeChatSpaceId("/chats/general", channels, spaces, { spaceId: "s1", atPath: "/chats" })).toBe("s2");
  });

  it("falls back to the first space the reader reads, then to the private space", () => {
    expect(activeChatSpaceId("/chats", channels, spaces, null)).toBe("s2");
    expect(activeChatSpaceId("/chats", channels, [], null)).toBe(CHAT_PRIVATE_SPACE);
  });
});

describe("chatSpaceSections", () => {
  const owned = space("s1", {
    groups: [
      { id: "g2", name: "Later", position: 1 },
      { id: "g1", name: "First", position: 0 },
    ],
  });
  const channels = [
    channel("b", { position: 1 }),
    channel("a", { position: 0 }),
    channel("in-g1", { spaceGroupId: "g1" }),
    channel("stale", { spaceGroupId: "gone", position: 2 }),
    channel("other", { spaceId: "s9" }),
  ];

  it("puts ungrouped channels on top, then each group by position", () => {
    const sections = chatSpaceSections(owned, channels);
    expect(sections.map((section) => section.group?.id ?? null)).toEqual([null, "g1", "g2"]);
    expect(sections[0]?.channels.map((c) => c.id)).toEqual(["a", "b", "stale"]);
    expect(sections[1]?.channels.map((c) => c.id)).toEqual(["in-g1"]);
    expect(sections[2]?.channels).toEqual([]);
  });

  it("opens the first text channel, also in a space an admin is not on", () => {
    const voiceFirst = [channel("v", { type: "VOICE" }), channel("x", { member: false, position: 1 }), channel("t", { position: 2 })];
    expect(firstChatSpaceChannel(space("s1"), voiceFirst)?.id).toBe("x");
    expect(firstChatSpaceChannel(space("s1"), [])).toBeUndefined();
  });
});

describe("chatSpaceUnread", () => {
  it("adds up the channels of one space", () => {
    const entry = { lastReadMessageId: null, lastReadAt: null };
    const unread: ChatUnreadResponse = {
      channels: [
        { id: "a", channelId: "a", spaceId: "s1", unread: 3, mentionCount: 1, ...entry },
        { id: "b", channelId: "b", spaceId: "s1", unread: 2, mentionCount: 0, ...entry },
        { id: "d", channelId: "d", spaceId: null, unread: 5, mentionCount: 5, ...entry },
      ],
      threads: [],
      total: 10,
      mentionTotal: 6,
    };
    expect(chatSpaceUnread(unread, "s1")).toEqual({ unread: 5, mentions: 1 });
    expect(chatSpaceUnread(undefined, "s1")).toEqual({ unread: 0, mentions: 0 });
  });
});

describe("collapsed groups", () => {
  it("reads only a list of ids", () => {
    expect(collapsedChatSpaceGroups({ chatCollapsedSpaceGroups: ["g1", 4] })).toEqual(["g1"]);
    expect(collapsedChatSpaceGroups({ chatCollapsedSpaceGroups: "g1" })).toEqual([]);
    expect(collapsedChatSpaceGroups(null)).toEqual([]);
  });

  it("toggles a group", () => {
    expect(toggleChatSpaceGroup(["g1"], "g2")).toEqual(["g1", "g2"]);
    expect(toggleChatSpaceGroup(["g1", "g2"], "g1")).toEqual(["g2"]);
  });
});

describe("chatSpaceInitials", () => {
  it("takes the first letters of the first two words", () => {
    expect(chatSpaceInitials("Korur Owners Club")).toBe("KO");
    expect(chatSpaceInitials("  korurtay ")).toBe("K");
    expect(chatSpaceInitials("çay ocağı")).toBe("ÇO");
  });
});
