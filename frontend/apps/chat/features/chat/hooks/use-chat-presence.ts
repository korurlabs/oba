"use client";

import { useMemo } from "react";
import { useChatMembers } from "./use-chat-messages";

/**
 * Whether a user is online, for the dot on their avatar: true or false for an
 * active member of the organization, undefined for anyone else (a former
 * member, nobody) and while the members load, so no dot shows. It reads the
 * organization's member list, which PRESENCE signals keep current; every
 * avatar shares that one query.
 */
export function useChatPresence(): (userId: string | null | undefined) => boolean | undefined {
  const { data: members } = useChatMembers();
  return useMemo(() => {
    const online = new Map((members ?? []).map((member) => [member.userId, member.online]));
    return (userId) => (userId ? online.get(userId) : undefined);
  }, [members]);
}
