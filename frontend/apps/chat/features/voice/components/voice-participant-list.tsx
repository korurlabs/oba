"use client";

import { useTranslations } from "next-intl";
import { MicOff } from "lucide-react";
import { cn } from "@oba/ui/lib/utils";
import { UserAvatar } from "@/components/ui/user-avatar";
import { chatPersonTone } from "@/features/chat/lib/chat-person-tone";
import { useVoiceChannelParticipants } from "../hooks/use-voice-participants";
import { useVoiceActiveSpeakers, useVoiceMutedParticipants } from "./voice-session-provider";

interface VoiceParticipantListProps {
  channelId: string;
  channelName: string;
}

/** "Live" on the row of a voice channel somebody is in. */
export function VoiceLiveMark({ channelId }: { channelId: string }) {
  const t = useTranslations("voice");
  if (useVoiceChannelParticipants(channelId).length === 0) return null;
  return (
    <span className="border-chat-online/50 text-chat-online shrink-0 rounded-[2px] border px-[5px] py-px font-mono text-[9px] leading-3 font-normal tracking-[0.12em] uppercase">
      {t("live")}
    </span>
  );
}

/**
 * Who is in a voice channel, under its row on a tree line, in join order: the
 * avatar's initials and the name of each. Nothing shows while nobody is in
 * the channel. While the user is in this channel's call, whoever speaks has a
 * ring around their avatar and whoever is muted a crossed-out microphone; of
 * a call the user is not in, neither is known.
 */
export function VoiceParticipantList({ channelId, channelName }: VoiceParticipantListProps) {
  const t = useTranslations("voice");
  const participants = useVoiceChannelParticipants(channelId);
  const speakers = useVoiceActiveSpeakers(channelId);
  const muted = useVoiceMutedParticipants(channelId);
  if (participants.length === 0) return null;

  return (
    <ul
      aria-label={t("participants", { name: channelName })}
      className="before:bg-chat-border relative flex flex-col pt-0.5 pb-1 pl-[31px] before:absolute before:top-0 before:bottom-3.5 before:left-[15px] before:w-px"
    >
      {participants.map((participant) => {
        const name = [participant.firstName, participant.lastName].filter(Boolean).join(" ");
        const speaking = speakers.has(participant.userId);
        return (
          <li
            key={participant.userId}
            data-speaking={speaking || undefined}
            className="before:bg-chat-border relative flex h-[26px] min-w-0 items-center gap-2 before:absolute before:top-[13px] before:-left-4 before:h-px before:w-2.5"
          >
            <UserAvatar
              user={{
                firstName: participant.firstName ?? undefined,
                lastName: participant.lastName ?? undefined,
              }}
              name={name || t("unknownParticipant")}
              size="xs"
              className="flex-1 gap-2"
              avatarClassName={cn("size-[18px]", speaking && "shadow-chat-speaking")}
              fallbackClassName={cn(chatPersonTone(participant.userId).avatar, "text-[7.5px]")}
              nameClassName="text-chat-muted text-[12.5px] font-normal"
            />
            {muted.has(participant.userId) && (
              <MicOff role="img" aria-label={t("muted")} className="text-chat-label size-3 shrink-0" />
            )}
          </li>
        );
      })}
    </ul>
  );
}
