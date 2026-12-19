import { describe, expect, it } from "bun:test";
import { chatChannelResponseSchema } from ".";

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
