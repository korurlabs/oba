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
  settleChatSpaceChoice,
  withChatSpaceGroupClosed,
} from "./chat-space";

function space(id: string, overrides: Partial<ChatSpaceResponse> = {}): ChatSpaceResponse {
  return {
    id,
    version: 0,
    name: id,
    position: 0,
    member: true,
    memberCount: 2,
    groups: [],
    organizationGroups: [],
    memberIds: [],
    users: {},
    createdAt: "2026-12-22T00:00:00Z",
    ...overrides,
  };
}

function channel(id: string, overrides: Partial<ChatChannelResponse> = {}): ChatChannelResponse {
  return {
    id,
    version: 0,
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
    expect(activeChatSpaceId("/direct/d1", channels, spaces, null)).toBe(CHAT_PRIVATE_SPACE);
    expect(activeChatSpaceId("/direct/d1", channels, spaces, { spaceId: "s1", atPath: "/chats/general" })).toBe(
      CHAT_PRIVATE_SPACE,
    );
  });

  it("shows a space picked on a direct conversation's page, which has no channel to open", () => {
    expect(activeChatSpaceId("/direct/d1", channels, spaces, { spaceId: "s1", atPath: "/direct/d1" })).toBe("s1");
  });

  it("keeps a rail pick while the path is the one it was made for", () => {
    expect(activeChatSpaceId("/chats/general", channels, spaces, { spaceId: "s1", atPath: "/chats/general" })).toBe(
      "s1",
    );
  });

  it("follows the open channel once the path moved on", () => {
    expect(activeChatSpaceId("/chats/general", channels, spaces, { spaceId: "s1", atPath: "/chats" })).toBe("s2");
  });

  it("ignores a pick whose space was deleted, but not the private space", () => {
    const at = "/chats/general";
    expect(activeChatSpaceId(at, channels, spaces, { spaceId: "gone", atPath: at })).toBe("s2");
    expect(activeChatSpaceId(at, channels, spaces, { spaceId: CHAT_PRIVATE_SPACE, atPath: at })).toBe(
      CHAT_PRIVATE_SPACE,
    );
  });

  it("falls back to the first space the reader reads, then to the private space", () => {
    expect(activeChatSpaceId("/chats", channels, spaces, null)).toBe("s2");
    expect(activeChatSpaceId("/chats", channels, [], null)).toBe(CHAT_PRIVATE_SPACE);
  });
});

describe("settleChatSpaceChoice", () => {
  it("forgets a pick once the reader left its path, so it does not come back there", () => {
    const pick = { spaceId: CHAT_PRIVATE_SPACE, atPath: "/chats/general" };
    const onPath = settleChatSpaceChoice(pick, "/chats/general");
    expect(onPath).toEqual({ ...pick, arrived: true });
    expect(settleChatSpaceChoice(onPath, "/chats/general")).toBe(onPath);

    const left = settleChatSpaceChoice(onPath, "/direct/d1");
    expect(left).toBeNull();
    expect(settleChatSpaceChoice(left, "/chats/general")).toBeNull();
  });

  it("keeps a pick until its navigation arrives", () => {
    const pick = { spaceId: "s1", atPath: "/chats/random" };
    expect(settleChatSpaceChoice(pick, "/chats/general")).toBe(pick);
    expect(settleChatSpaceChoice(pick, "/chats/random")).toEqual({ ...pick, arrived: true });
  });
});

describe("chatSpaceSections", () => {
  const owned = space("s1", {
    groups: [
      { id: "g2", version: 0, name: "Later", position: 1 },
      { id: "g1", version: 0, name: "First", position: 0 },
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
  it("adds up the channels of one space and the threads in them", () => {
    const entry = { lastReadMessageId: null, lastReadAt: null };
    const unread: ChatUnreadResponse = {
      channels: [
        { id: "a", channelId: "a", spaceId: "s1", unread: 3, mentionCount: 1, ...entry },
        { id: "b", channelId: "b", spaceId: "s1", unread: 2, mentionCount: 0, ...entry },
        { id: "d", channelId: "d", spaceId: null, unread: 5, mentionCount: 5, ...entry },
      ],
      threads: [
        { id: "t1", channelId: "a", spaceId: "s1", unread: 4, mentionCount: 2, ...entry },
        { id: "t2", channelId: "b", unread: 1, mentionCount: 0, ...entry },
        { id: "t3", channelId: "c", spaceId: "s2", unread: 7, mentionCount: 7, ...entry },
      ],
      total: 22,
      mentionTotal: 15,
    };
    expect(chatSpaceUnread(unread, "s1")).toEqual({ unread: 10, mentions: 3 });
    expect(chatSpaceUnread(undefined, "s1")).toEqual({ unread: 0, mentions: 0 });
  });
});

describe("collapsed groups", () => {
  it("reads only a list of ids", () => {
    expect(collapsedChatSpaceGroups({ chatCollapsedSpaceGroups: ["g1", 4] })).toEqual(["g1"]);
    expect(collapsedChatSpaceGroups({ chatCollapsedSpaceGroups: "g1" })).toEqual([]);
    expect(collapsedChatSpaceGroups(null)).toEqual([]);
  });

  it("closes or opens a group that is in the other state", () => {
    expect(withChatSpaceGroupClosed(["g1"], "g2", true)).toEqual(["g1", "g2"]);
    expect(withChatSpaceGroupClosed(["g1", "g2"], "g1", false)).toEqual(["g2"]);
  });

  it("keeps a group that already is in the wanted state", () => {
    expect(withChatSpaceGroupClosed(["g1"], "g1", true)).toEqual(["g1"]);
    expect(withChatSpaceGroupClosed(["g1"], "g2", false)).toEqual(["g1"]);
  });
});

describe("chatSpaceInitials", () => {
  it("takes the first letters of the first two words, or two letters of one word", () => {
    expect(chatSpaceInitials("Korur Owners Club")).toBe("KO");
    expect(chatSpaceInitials("  korurtay ")).toBe("KO");
    expect(chatSpaceInitials("x")).toBe("X");
    expect(chatSpaceInitials("çay ocağı")).toBe("ÇO");
  });
});
