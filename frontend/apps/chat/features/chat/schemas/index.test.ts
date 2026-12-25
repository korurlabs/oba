import { describe, expect, it } from "bun:test";
import {
  chatChannelCreateRequestSchema,
  chatChannelResponseSchema,
  chatChannelUpdateRequestSchema,
  chatComposerSchema,
  chatSignalSchema,
  chatUserSignalSchema,
  parseChatTokens,
} from ".";

const channel = {
  id: "channel-1",
  version: 1,
  name: "Standup",
  slug: "standup",
  purpose: "GENERAL",
  visibility: "PUBLIC",
  member: true,
  memberCount: 4,
  spaceId: "space-1",
  spaceGroupId: null,
  position: 0,
  topic: "Daily sync",
  createdAt: "2026-12-19T10:00:00Z",
};

describe("chatChannelResponseSchema", () => {
  it("parses a voice channel, so the channel list keeps loading when one exists", () => {
    const parsed = chatChannelResponseSchema.parse({ ...channel, type: "VOICE" });

    expect(parsed.type).toBe("VOICE");
  });

  it("refuses an unknown channel type", () => {
    const result = chatChannelResponseSchema.safeParse({ ...channel, type: "VIDEO" });

    expect(result.success).toBe(false);
  });
});

describe("channel requests", () => {
  const request = { name: "Lounge", purpose: "GENERAL" };

  it("sends the type on create", () => {
    expect(chatChannelCreateRequestSchema.parse({ ...request, type: "VOICE" }).type).toBe("VOICE");
  });

  it("leaves the type out of an update, since it never changes", () => {
    const update = { ...request, spaceId: "space-1", spaceGroupId: null, topic: null, version: 1, type: "VOICE" };
    expect(chatChannelUpdateRequestSchema.parse(update)).not.toHaveProperty("type");
  });

  it("asks for every field of an update, since the server keeps what is left out without a version", () => {
    expect(chatChannelUpdateRequestSchema.safeParse(request).error?.issues.map((issue) => issue.path[0])).toEqual([
      "spaceId",
      "spaceGroupId",
      "topic",
      "version",
    ]);
  });
});

describe("VOICE_STATE signal", () => {
  const signal = {
    type: "VOICE_STATE",
    channelId: "channel-1",
    participants: [{ userId: "user-1", joinedAt: "2026-12-19T10:05:00.123456Z" }],
  };

  it("is read on the organization topic and on the reader's queue", () => {
    expect(chatSignalSchema.parse(signal).type).toBe("VOICE_STATE");
    expect(chatUserSignalSchema.parse(signal).type).toBe("VOICE_STATE");
  });

  it("refuses a join time without a zone", () => {
    const naive = {
      ...signal,
      participants: [{ userId: "user-1", joinedAt: "2026-12-19T10:05:00" }],
    };

    expect(chatSignalSchema.safeParse(naive).success).toBe(false);
  });
});

describe("SPACE_CHANGED signal", () => {
  it("is read on the reader's queue only", () => {
    const signal = { type: "SPACE_CHANGED", spaceId: "space-1" } as const;

    expect(chatUserSignalSchema.parse(signal)).toEqual(signal);
    expect(chatSignalSchema.safeParse(signal).success).toBe(false);
  });
});

/** A distinct ID per number, with letters so that its case can differ. */
const uuid = (index: number) => `abcdef00-0000-4000-8000-${String(index).padStart(12, "0")}`;

describe("parseChatTokens", () => {
  it("lists the tickets in text order over both token forms, without other items", () => {
    const tokens = parseChatTokens(
      `<#ticket:${uuid(2)}> <#kalkan_page:${uuid(9)}> <#${uuid(1)}> <#${uuid(2).toUpperCase()}> <#ticket:${uuid(3)}>`
    );

    expect(tokens.ticketIds).toEqual([uuid(2), uuid(1), uuid(3)]);
    expect(tokens.entities).toEqual([
      { type: "TICKET", id: uuid(2) },
      { type: "KALKAN_PAGE", id: uuid(9) },
      { type: "TICKET", id: uuid(1) },
      { type: "TICKET", id: uuid(3) },
    ]);
  });

  it("keeps reading users, everyone and here, and skips code", () => {
    const tokens = parseChatTokens(
      `<@${uuid(1)}> <@everyone> <@here> \`<@${uuid(2)}> <#ticket:${uuid(3)}>\``
    );

    expect(tokens).toEqual({
      userIds: [uuid(1)],
      mentionsEveryone: true,
      mentionsHere: true,
      entities: [],
      ticketIds: [],
    });
  });
});

describe("chatComposerSchema item limit", () => {
  const types = ["ticket:", "", "kalkan_page:", "document:", "relation:"];
  const items = (count: number) =>
    Array.from({ length: count }, (_, index) => `<#${types[index % types.length]}${uuid(index)}>`);
  const problems = (tokens: string[]) =>
    chatComposerSchema
      .safeParse({ content: tokens.join(" "), files: [] })
      .error?.issues.map((issue) => issue.message) ?? [];

  it("accepts 10 items of mixed types and refuses 11", () => {
    expect(problems(items(10))).toEqual([]);
    expect(problems(items(11))).toEqual(["chat.composer.tooManyTicketRefs"]);
  });

  it("counts a ticket written in both forms once", () => {
    expect(problems([...items(10), `<#${uuid(0)}>`, `<#ticket:${uuid(1)}>`])).toEqual([]);
  });

  it("does not count an item inside code", () => {
    expect(problems([...items(10), `\`<#document:${uuid(99)}>\``])).toEqual([]);
  });
});
