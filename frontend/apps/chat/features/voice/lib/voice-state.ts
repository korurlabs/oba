import type { ChatVoiceChannelState, ChatVoiceParticipant, ChatVoiceStateSignal } from "../schemas";

/** The name parts of a user, as the participants list and the chat members carry them. */
export interface VoiceParticipantName {
  firstName: string | null;
  lastName: string | null;
}

export interface VoiceStatePatch {
  /** Every channel's participants with the signalled channel replaced; a channel nobody is in is dropped. */
  states: ChatVoiceChannelState[];
  /** True when a signalled user has no known name, so the list must be fetched for it. */
  missingNames: boolean;
}

/**
 * Applies a `VOICE_STATE` signal to the cached participants of every channel.
 * The signal holds ids only, so each participant takes the name it already
 * has in any channel (someone moving between channels), else the one `names`
 * holds (the organization's members); a user found in neither is kept with no
 * name and reported in `missingNames`.
 */
export function applyVoiceStateSignal(
  states: readonly ChatVoiceChannelState[],
  signal: ChatVoiceStateSignal,
  names: ReadonlyMap<string, VoiceParticipantName>
): VoiceStatePatch {
  const known = new Map<string, VoiceParticipantName>(names);
  for (const state of states) {
    for (const participant of state.participants) known.set(participant.userId, participant);
  }

  let missingNames = false;
  const participants: ChatVoiceParticipant[] = signal.participants.map((entry) => {
    const name = known.get(entry.userId);
    if (!name) missingNames = true;
    return {
      userId: entry.userId,
      firstName: name?.firstName ?? null,
      lastName: name?.lastName ?? null,
      joinedAt: entry.joinedAt,
    };
  });

  const others = states.filter((state) => state.channelId !== signal.channelId);
  const next =
    participants.length > 0 ? [...others, { channelId: signal.channelId, participants }] : others;
  return { states: next, missingNames };
}
