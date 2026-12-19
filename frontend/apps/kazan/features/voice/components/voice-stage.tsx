"use client";

import { useEffect, useRef } from "react";
import type { Track } from "livekit-client";
import { useTranslations } from "next-intl";
import { Loader2, Volume2 } from "lucide-react";
import { useRouter } from "@oba/shared/libs/i18n/navigation";
import { cn } from "@oba/ui/lib/utils";
import { Button } from "@/components/ui/button";
import { EmptyState } from "@oba/ui/sky/page-states";
import { UserAvatar } from "@/components/ui/user-avatar";
import { useChatChannels } from "@/features/chat/hooks/use-chat-channels";
import { CHATS_PATH } from "@/features/chat/lib/chat-route";
import { ChatChannelType } from "@/features/chat/schemas";
import { useVoiceChannelParticipants } from "../hooks/use-voice-participants";
import type { VoiceStageParticipant } from "../lib/voice-session";
import { useVoiceSession } from "./voice-session-provider";

/**
 * A voice channel's page: one tile per person in the call, with their
 * camera or their initials and a ring while they speak, and every shared
 * screen large above them. While the user is in another call or in none, it
 * lists who is in this one and offers to join. A channel the reader loses
 * (deleted, made private without them) sends them to the chat.
 */
export function VoiceStage({ channelId }: { channelId: string }) {
  const t = useTranslations("voice");
  const router = useRouter();
  const session = useVoiceSession();
  const { data: channels, isSuccess, isError } = useChatChannels();
  const listed = useVoiceChannelParticipants(channelId);
  const channel = channels?.find((candidate) => candidate.id === channelId);
  const lost = isSuccess && (!channel?.member || channel.type !== ChatChannelType.VOICE);

  useEffect(() => {
    if (lost) router.replace(CHATS_PATH);
  }, [lost, router]);
  if (lost) return null;
  if (!channel) {
    // The channel list is shared with the sidebar, which offers its retry.
    return isError ? (
      <div className="p-4">
        <EmptyState title={t("stageLoadFailed")} description={t("stageLoadFailedHint")} />
      </div>
    ) : (
      <div className="flex h-full items-center justify-center" role="status" aria-label={t("connecting")}>
        <Loader2 className="text-muted-foreground size-6 animate-spin" />
      </div>
    );
  }

  const inCall = session.channel?.id === channelId;
  // Until the room is up, the people come from the sidebar's list, without video.
  const people: readonly VoiceStageParticipant[] =
    inCall && session.participants.length > 0
      ? session.participants
      : listed.map((participant) => ({
          identity: participant.userId,
          name:
            [participant.firstName, participant.lastName].filter(Boolean).join(" ") ||
            t("unknownParticipant"),
          local: false,
          camera: null,
          screen: null,
        }));
  const speakers = inCall ? session.activeSpeakerIds : undefined;

  return (
    <div className="flex h-full flex-col">
      <header className="border-border bg-card flex items-center gap-2 border-b px-4 py-3 lg:px-6">
        <Volume2 className="text-muted-foreground size-4 shrink-0" aria-hidden />
        <h1 className="kazan-grid-heading min-w-0 flex-1 truncate text-sm">{channel.name}</h1>
        {!inCall && (
          <Button size="sm" className="h-8" onClick={() => session.join(channel)}>
            {t("join")}
          </Button>
        )}
      </header>
      {people.length === 0 ? (
        <div className="p-4">
          <EmptyState title={t("stageEmpty")} description={t("stageEmptyHint")} />
        </div>
      ) : (
        <div className="flex min-h-0 flex-1 flex-col gap-3 overflow-y-auto p-4 lg:p-6">
          {people.map(
            (person) =>
              person.screen && (
                <figure key={`${person.identity}-screen`} className="relative bg-black">
                  <VoiceVideo track={person.screen} className="max-h-[70vh] object-contain" />
                  <Caption>{t("screenOf", { name: person.name })}</Caption>
                </figure>
              )
          )}
          <ul
            aria-label={t("participants", { name: channel.name })}
            className="grid grid-cols-[repeat(auto-fill,minmax(12rem,1fr))] gap-3"
          >
            {people.map((person) => {
              const speaking = !!speakers?.has(person.identity);
              return (
                <li
                  key={person.identity}
                  data-speaking={speaking || undefined}
                  className={cn(
                    "bg-muted relative flex aspect-video items-center justify-center overflow-hidden ring-2 ring-transparent",
                    speaking && "ring-emerald-500"
                  )}
                >
                  {person.camera ? (
                    <VoiceVideo
                      track={person.camera}
                      // The user sees their own camera as a mirror, as every call app shows it.
                      className={cn("object-cover", person.local && "-scale-x-100")}
                    />
                  ) : (
                    <UserAvatar user={{ name: person.name }} size="lg" showName={false} />
                  )}
                  <Caption>{person.name}</Caption>
                </li>
              );
            })}
          </ul>
        </div>
      )}
    </div>
  );
}

function Caption({ children }: { children: string }) {
  return (
    <span className="absolute bottom-1 left-1 max-w-[calc(100%-0.5rem)] truncate bg-black/60 px-1.5 py-0.5 text-xs text-white">
      {children}
    </span>
  );
}

/** Plays a camera or screen track; its sound, if any, plays through the call's audio elements. */
function VoiceVideo({ track, className }: { track: Track; className?: string }) {
  const ref = useRef<HTMLVideoElement>(null);
  useEffect(() => {
    const element = ref.current;
    if (!element) return;
    track.attach(element);
    return () => {
      track.detach(element);
    };
  }, [track]);
  return <video ref={ref} autoPlay playsInline muted className={cn("size-full", className)} />;
}
