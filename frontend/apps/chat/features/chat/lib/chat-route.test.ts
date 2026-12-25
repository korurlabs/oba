import { describe, expect, it } from "bun:test";
import type { ChatChannelResponse } from "../schemas";
import { chatRouteChannel, firstReadableChatChannel, isChatServedChannel } from "./chat-route";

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

describe("firstReadableChatChannel", () => {
  it("opens the first text channel of a space the reader is on, in server order", () => {
    const channels = [
      channel("updates", { purpose: "DAILY_UPDATES", spaceId: null }),
      channel("lounge", { type: "VOICE" }),
      channel("oversight", { member: false }),
      channel("general"),
    ];

    expect(firstReadableChatChannel(channels)?.id).toBe("general");
  });

  it("opens a channel of a space an admin only oversees when there is no other", () => {
    expect(firstReadableChatChannel([channel("oversight", { member: false })])?.id).toBe("oversight");
  });

  it("skips the channels given as lost", () => {
    const channels = [channel("general"), channel("random")];

    expect(firstReadableChatChannel(channels, new Set(["general"]))?.id).toBe("random");
    expect(firstReadableChatChannel(channels, new Set(["general", "random"]))).toBeUndefined();
  });
});

describe("chatRouteChannel", () => {
  it("finds a channel of a space an admin is not on by its slug", () => {
    const oversight = channel("oversight", { member: false });

    expect(chatRouteChannel("/chats/oversight", [oversight])).toBe(oversight);
  });

  it("names no channel of Kazan", () => {
    const kazans = [channel("updates", { purpose: "DAILY_UPDATES" }), channel("pulls", { purpose: "PULL_REQUESTS" })];

    expect(chatRouteChannel("/chats/updates", kazans)).toBeUndefined();
    expect(chatRouteChannel("/chats/pulls", kazans)).toBeUndefined();
    expect(kazans.some(isChatServedChannel)).toBe(false);
  });

  it("names none on another path or for an unknown slug", () => {
    for (const path of ["/chats", "/chats/", "/chats/general/more", "/other/general", "/chats/gone"]) {
      expect(chatRouteChannel(path, [channel("general")])).toBeUndefined();
    }
  });
});
