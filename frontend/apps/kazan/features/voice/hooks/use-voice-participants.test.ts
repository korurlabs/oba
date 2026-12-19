import { describe, expect, it } from "bun:test";
import { QueryClient } from "@tanstack/react-query";
import { CHAT_KEYS } from "@/features/chat/hooks/query-keys";
import type { ChatVoiceChannelState, ChatVoiceStateSignal } from "../schemas";
import { applyVoiceStateToCache, VOICE_KEYS } from "./use-voice-participants";

const ORG = "org-1";
const key = VOICE_KEYS.participants(ORG);
const signal: ChatVoiceStateSignal = {
  type: "VOICE_STATE",
  channelId: "lounge",
  participants: [{ userId: "alan", joinedAt: "2026-12-19T10:00:00Z" }],
};

function newCache(): QueryClient {
  return new QueryClient({ defaultOptions: { queries: { retry: false } } });
}

describe("applyVoiceStateToCache", () => {
  it("writes nothing while the list was never loaded", async () => {
    const queryClient = newCache();

    await applyVoiceStateToCache(queryClient, ORG, signal);

    expect(queryClient.getQueryData(key)).toBeUndefined();
  });

  it("patches the list with the name of an organization member", async () => {
    const queryClient = newCache();
    queryClient.setQueryData<ChatVoiceChannelState[]>(key, []);
    queryClient.setQueryData(CHAT_KEYS.members(ORG), [
      {
        userId: "alan",
        firstName: "Alan",
        lastName: "Turing",
        email: null,
        role: "MEMBER",
        online: true,
      },
    ]);

    await applyVoiceStateToCache(queryClient, ORG, signal);

    expect(queryClient.getQueryData(key)).toEqual([
      {
        channelId: "lounge",
        participants: [
          {
            userId: "alan",
            firstName: "Alan",
            lastName: "Turing",
            joinedAt: "2026-12-19T10:00:00Z",
          },
        ],
      },
    ]);
    expect(queryClient.getQueryState(key)?.isInvalidated).toBe(false);
  });

  it("marks the list stale when a participant has no known name", async () => {
    const queryClient = newCache();
    queryClient.setQueryData<ChatVoiceChannelState[]>(key, []);

    await applyVoiceStateToCache(queryClient, ORG, signal);

    expect(queryClient.getQueryState(key)?.isInvalidated).toBe(true);
  });
});
