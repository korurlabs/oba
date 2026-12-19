"use client";

import { useTranslations } from "next-intl";
import { cn } from "@oba/ui/lib/utils";
import { UserAvatar } from "@/components/ui/user-avatar";
import { useVoiceChannelParticipants } from "../hooks/use-voice-participants";

interface VoiceParticipantListProps {
  channelId: string;
  channelName: string;
  className?: string;
}

/**
 * Who is in a voice channel, under its sidebar row, in join order: the
 * avatar's initials and the name of each. Nothing shows while nobody is in
 * the channel.
 */
export function VoiceParticipantList({
  channelId,
  channelName,
  className,
}: VoiceParticipantListProps) {
  const t = useTranslations("voice");
  const participants = useVoiceChannelParticipants(channelId);
  if (participants.length === 0) return null;

  return (
    <ul
      aria-label={t("participants", { name: channelName })}
      className={cn("flex flex-col gap-0.5 py-0.5 pl-6", className)}
    >
      {participants.map((participant) => {
        const name = [participant.firstName, participant.lastName].filter(Boolean).join(" ");
        return (
          <li key={participant.userId} className="flex min-w-0 items-center py-0.5">
            <UserAvatar
              user={{
                firstName: participant.firstName ?? undefined,
                lastName: participant.lastName ?? undefined,
              }}
              name={name || t("unknownParticipant")}
              size="xs"
              nameClassName="text-sidebar-foreground/80 text-xs font-normal"
            />
          </li>
        );
      })}
    </ul>
  );
}
