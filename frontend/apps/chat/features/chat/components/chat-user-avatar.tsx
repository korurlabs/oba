"use client";

import { UserAvatar, type UserAvatarProps } from "@/components/ui/user-avatar";
import { cn } from "@/lib/utils";
import { useChatPresence } from "../hooks/use-chat-presence";
import { chatPersonTone } from "../lib/chat-person-tone";

/**
 * A user's avatar in chat, in the person's own colour, with the green or grey
 * dot of whether they are online, read from the organization's members by
 * `userId`. No dot for someone who is not an active member. An explicit `online` wins.
 */
export function ChatUserAvatar({
  userId,
  online,
  fallbackClassName,
  ...props
}: UserAvatarProps & { userId: string | null | undefined }) {
  const presence = useChatPresence();
  return (
    <UserAvatar
      {...props}
      online={online ?? presence(userId)}
      fallbackClassName={cn(userId && chatPersonTone(userId).avatar, fallbackClassName)}
    />
  );
}
