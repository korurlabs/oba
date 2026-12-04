import { describe, expect, it } from "bun:test";
import type {
  ChatChannelResponse,
  ChatDirectConversation,
  ChatMessageResponse,
  ChatUnread,
} from "@/lib/schemas/chat";
import {
  chatDirectTitle,
  chatDirectUnread,
  chatForwardTargets,
  chatSystemText,
} from "@/components/chat/chatDirectModel";

const ME = "me";
const user = (userId: string, firstName: string | null, email: string | null = null) => ({
  userId,
  firstName,
  lastName: null,
  email,
  member: true,
});

function conversation(overrides: Partial<ChatDirectConversation>): ChatDirectConversation {
  return {
    id: "c1",
    kind: "ONE_TO_ONE",
    name: null,
    ownerId: null,
    memberIds: [ME, "ada"],
    users: {
      [ME]: user(ME, "Me"),
      ada: user("ada", "Ada"),
      alan: user("alan", "Alan"),
      grace: user("grace", "Grace"),
    },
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
    expect(chatDirectTitle(conversation({ kind: "GROUP", name: "Release crew" }), ME, labels)).toBe(
      "Release crew"
    );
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
      {
        id: "general",
        channelId: "general",
        unread: 4,
        mentionCount: 0,
        lastReadMessageId: null,
        lastReadAt: null,
      },
      {
        id: "dm",
        channelId: "dm",
        unread: 2,
        mentionCount: 2,
        lastReadMessageId: null,
        lastReadAt: null,
      },
      {
        id: "read",
        channelId: "read",
        unread: 0,
        mentionCount: 0,
        lastReadMessageId: null,
        lastReadAt: null,
      },
    ],
    threads: [],
    total: 6,
    mentionTotal: 2,
  } as ChatUnread;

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
    expect(chatSystemText(message({ systemUserIds: ["alan"] }), "ada", "unknown", "you")?.key).toBe(
      "membersAddedByMe"
    );
  });

  it("tells the reader they own the group now", () => {
    expect(
      chatSystemText(message({ systemEvent: "OWNER_CHANGED", systemUserIds: [ME] }), ME, "?", "you")
        ?.key
    ).toBe("meOwner");
  });

  it("reads a rename without a name as removing it", () => {
    expect(
      chatSystemText(message({ systemEvent: "GROUP_RENAMED", content: "" }), ME, "?", "you")?.key
    ).toBe("groupNameRemoved");
  });

  it("is null for a message a person wrote", () => {
    expect(chatSystemText(message({ systemEvent: null }), ME, "?", "you")).toBeNull();
  });
});

describe("chatForwardTargets", () => {
  it("lists the reader's conversations, then the channels the reader is in", () => {
    const channels = [
      { id: "general", name: "general", member: true },
      { id: "secret", name: "secret", member: false },
    ] as ChatChannelResponse[];
    const targets = chatForwardTargets(
      channels,
      [conversation({ kind: "GROUP", id: "g" })],
      () => "Crew"
    );
    expect(targets).toEqual([
      { id: "g", title: "Crew", kind: "group" },
      { id: "general", title: "general", kind: "channel" },
    ]);
  });
});
