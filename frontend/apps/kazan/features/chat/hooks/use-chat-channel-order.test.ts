import { describe, expect, it } from "bun:test";
import type { ChatChannelResponse } from "../schemas";
import { firstReadableChatChannel } from "./use-chat-channel-order";

describe("firstReadableChatChannel", () => {
  it("never opens a voice channel by default, since it holds no messages", () => {
    const channels = [
      { id: "lounge", type: "VOICE", purpose: "GENERAL", member: true },
      { id: "general", type: "TEXT", purpose: "GENERAL", member: true },
    ] as ChatChannelResponse[];

    expect(firstReadableChatChannel(channels)?.id).toBe("general");
  });
});
