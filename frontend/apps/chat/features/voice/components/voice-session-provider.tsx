"use client";

import {
  createContext,
  useContext,
  useEffect,
  useRef,
  useState,
  useSyncExternalStore,
  type ReactNode,
} from "react";
import { useTranslations } from "next-intl";
import { toast } from "sonner";
import { requireChatData } from "@/features/chat/api";
import { useChatOrganizationId } from "@/features/chat/hooks/use-chat-messages";
import { issueChatVoiceToken } from "../api";
import {
  IDLE_VOICE_SESSION,
  VoiceSession,
  type VoiceChannelRef,
  type VoiceSessionSnapshot,
} from "../lib/voice-session";
import { chatVoiceTokenResponseSchema } from "../schemas";

export interface VoiceSessionValue extends VoiceSessionSnapshot {
  join: (channel: VoiceChannelRef) => void;
  leave: () => void;
  toggleMic: () => void;
  toggleDeafen: () => void;
  toggleCamera: () => void;
  toggleScreenShare: () => void;
  startAudio: () => void;
}

const VoiceSessionContext = createContext<VoiceSessionValue | null>(null);

const NOBODY: ReadonlySet<string> = new Set();

/** The tab's voice call; throws outside `VoiceSessionProvider`. */
export function useVoiceSession(): VoiceSessionValue {
  const value = useContext(VoiceSessionContext);
  if (!value) throw new Error("useVoiceSession must be used inside VoiceSessionProvider");
  return value;
}

/** Who speaks in `channelId` while the user is in its call; empty for any other channel or outside the provider. */
export function useVoiceActiveSpeakers(channelId: string): ReadonlySet<string> {
  const value = useContext(VoiceSessionContext);
  return value?.channel?.id === channelId ? value.activeSpeakerIds : NOBODY;
}

/** Whose microphone is off in `channelId` while the user is in its call; empty for any other channel or outside the provider. */
export function useVoiceMutedParticipants(channelId: string): ReadonlySet<string> {
  const value = useContext(VoiceSessionContext);
  return value?.channel?.id === channelId ? value.mutedIds : NOBODY;
}

/**
 * Holds the tab's voice call above every page, so the call goes on while
 * the user moves through Chat. The call ends on leave, on an organization
 * switch and when the tab is closed or left, and every failure is told in a
 * toast.
 */
export function VoiceSessionProvider({ children }: { children: ReactNode }) {
  const t = useTranslations("voice.notices");
  const [session] = useState(
    () =>
      new VoiceSession({
        loadLiveKit: () => import("livekit-client"),
        issueToken: async (channelId) =>
          chatVoiceTokenResponseSchema.parse(requireChatData(await issueChatVoiceToken(channelId))),
        audioContainer: () => document.body,
      })
  );
  useEffect(() => {
    session.setNotifier((notice) => {
      if (notice === "connectedElsewhere") toast.warning(t(notice));
      else toast.error(t(notice));
    });
  }, [session, t]);
  const snapshot = useSyncExternalStore(
    session.subscribe,
    session.getSnapshot,
    () => IDLE_VOICE_SESSION
  );

  // A call belongs to the organization it was joined in.
  const orgId = useChatOrganizationId();
  const joinedOrgId = useRef(orgId);
  useEffect(() => {
    if (joinedOrgId.current !== orgId) session.perform(() => session.leave());
    joinedOrgId.current = orgId;
  }, [orgId, session]);

  useEffect(() => {
    const onPageHide = () => session.perform(() => session.leave());
    window.addEventListener("pagehide", onPageHide);
    return () => {
      window.removeEventListener("pagehide", onPageHide);
      session.perform(() => session.leave());
    };
  }, [session]);

  const value: VoiceSessionValue = {
    ...snapshot,
    join: (channel) => session.perform(() => session.join(channel)),
    leave: () => session.perform(() => session.leave()),
    toggleMic: () => session.perform(() => session.toggleMic()),
    toggleDeafen: () => session.perform(() => session.toggleDeafen()),
    toggleCamera: () => session.perform(() => session.toggleCamera()),
    toggleScreenShare: () => session.perform(() => session.toggleScreenShare()),
    startAudio: () => session.perform(() => session.startAudio()),
  };

  return <VoiceSessionContext.Provider value={value}>{children}</VoiceSessionContext.Provider>;
}
