import { describe, expect, it } from "bun:test";
import {
  chatChannelCreateRequestSchema,
  chatChannelResponseSchema,
  chatChannelUpdateRequestSchema,
  chatSignalSchema,
  chatUserSignalSchema,
} from ".";

const channel = {
  id: "channel-1",
  name: "Standup",
  slug: "standup",
  purpose: "GENERAL",
  visibility: "PUBLIC",
  member: true,
  memberCount: 4,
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
  const request = { name: "Lounge", visibility: "PUBLIC", purpose: "GENERAL" };

  it("sends the type on create", () => {
    expect(chatChannelCreateRequestSchema.parse({ ...request, type: "VOICE" }).type).toBe("VOICE");
  });

  it("leaves the type out of an update, since it never changes", () => {
    expect(chatChannelUpdateRequestSchema.parse({ ...request, type: "VOICE" })).not.toHaveProperty(
      "type"
    );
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
