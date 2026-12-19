"use client";

import { useQuery, type QueryClient } from "@tanstack/react-query";
import { useKazanOpen } from "@/components/layout/use-kazan-access";
import { requireChatData } from "@/features/chat/api";
import { CHAT_KEYS } from "@/features/chat/hooks/query-keys";
import { useChatOrganizationId } from "@/features/chat/hooks/use-chat-messages";
import type { ChatMemberResponse } from "@/features/chat/schemas";
import { listChatVoiceParticipants } from "../api";
import { applyVoiceStateSignal } from "../lib/voice-state";
import type { ChatVoiceChannelState, ChatVoiceParticipant, ChatVoiceStateSignal } from "../schemas";

/** Under the chat's organization keys, so an organization switch never shows another organization's calls. */
export const VOICE_KEYS = {
  all: (orgId: string) => [...CHAT_KEYS.all(orgId), "voice"] as const,
  participants: (orgId: string) => [...VOICE_KEYS.all(orgId), "participants"] as const,
};

const NO_PARTICIPANTS: readonly ChatVoiceParticipant[] = [];

/**
 * Who is in each voice channel the reader can read. Loaded by the first
 * voice row that shows, so an organization without voice channels never asks;
 * `VOICE_STATE` signals keep it current (`applyVoiceStateToCache`), and a
 * reconnect refetches it.
 */
export function useVoiceParticipants() {
  const orgId = useChatOrganizationId();
  const kazanOpen = useKazanOpen();
  return useQuery({
    queryKey: VOICE_KEYS.participants(orgId ?? ""),
    queryFn: async () => requireChatData(await listChatVoiceParticipants()),
    enabled: !!orgId && kazanOpen,
  });
}

/** The participants of one voice channel, in join order; empty while nobody is in it or the list loads. */
export function useVoiceChannelParticipants(channelId: string): readonly ChatVoiceParticipant[] {
  const { data } = useVoiceParticipants();
  return data?.find((state) => state.channelId === channelId)?.participants ?? NO_PARTICIPANTS;
}

/**
 * Writes a `VOICE_STATE` signal into the cached participants. Names come
 * from the cached list itself and the organization's members; a participant
 * neither knows (someone who joined the organization since) refetches the
 * list. Nothing is written while the list was never loaded: its first fetch
 * returns the current state. A first fetch already in flight may have been
 * answered before this change, so it is restarted.
 */
export async function applyVoiceStateToCache(
  queryClient: QueryClient,
  orgId: string,
  signal: ChatVoiceStateSignal
): Promise<void> {
  const key = VOICE_KEYS.participants(orgId);
  const states = queryClient.getQueryData<ChatVoiceChannelState[]>(key);
  if (!states) {
    if (queryClient.getQueryState(key)?.fetchStatus === "fetching") {
      // An invalidation alone joins a first fetch in flight instead of starting one.
      await queryClient.cancelQueries({ queryKey: key });
      await queryClient.invalidateQueries({ queryKey: key });
    }
    return;
  }
  const members = queryClient.getQueryData<ChatMemberResponse[]>(CHAT_KEYS.members(orgId)) ?? [];
  const names = new Map(members.map((member) => [member.userId, member]));
  const patch = applyVoiceStateSignal(states, signal, names);
  queryClient.setQueryData<ChatVoiceChannelState[]>(key, patch.states);
  if (patch.missingNames) await queryClient.invalidateQueries({ queryKey: key });
}
