import { describe, expect, it } from "bun:test";
import type { ChatVoiceChannelState, ChatVoiceStateSignal } from "../schemas";
import { applyVoiceStateSignal, type VoiceParticipantName } from "./voice-state";

const ada = {
  userId: "ada",
  firstName: "Ada",
  lastName: "Lovelace",
  joinedAt: "2026-12-19T10:00:00Z",
};
const states: ChatVoiceChannelState[] = [
  { channelId: "lounge", participants: [ada] },
  { channelId: "standup", participants: [] },
];
const members = new Map<string, VoiceParticipantName>([
  ["alan", { firstName: "Alan", lastName: "Turing" }],
]);

function signal(channelId: string, userIds: string[]): ChatVoiceStateSignal {
  return {
    type: "VOICE_STATE",
    channelId,
    participants: userIds.map((userId, index) => ({
      userId,
      joinedAt: `2026-12-19T10:0${index + 1}:00Z`,
    })),
  };
}

describe("applyVoiceStateSignal", () => {
  it("names a joining member from the organization's members, in the signal's order", () => {
    const patch = applyVoiceStateSignal(states, signal("lounge", ["ada", "alan"]), members);

    expect(patch.missingNames).toBe(false);
    const lounge = patch.states.find((state) => state.channelId === "lounge");
    expect(lounge?.participants.map((participant) => participant.firstName)).toEqual([
      "Ada",
      "Alan",
    ]);
    expect(lounge?.participants[1]?.joinedAt).toBe("2026-12-19T10:02:00Z");
  });

  it("keeps the name of someone moving to another channel and drops the channel they left", () => {
    const moved = applyVoiceStateSignal(states, signal("standup", ["ada"]), new Map());
    const patch = applyVoiceStateSignal(moved.states, signal("lounge", []), new Map());

    expect(moved.missingNames).toBe(false);
    expect(patch.states).toEqual([
      { channelId: "standup", participants: [{ ...ada, joinedAt: "2026-12-19T10:01:00Z" }] },
    ]);
  });

  it("reports a user nobody knows, so the list is fetched for the name", () => {
    const patch = applyVoiceStateSignal(states, signal("lounge", ["grace"]), members);

    expect(patch.missingNames).toBe(true);
    expect(patch.states.find((state) => state.channelId === "lounge")?.participants).toEqual([
      { userId: "grace", firstName: null, lastName: null, joinedAt: "2026-12-19T10:01:00Z" },
    ]);
  });
});
