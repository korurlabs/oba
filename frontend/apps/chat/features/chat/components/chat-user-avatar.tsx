"use client";

import { UserAvatar, type UserAvatarProps } from "@/components/ui/user-avatar";
import { useChatPresence } from "../hooks/use-chat-presence";

/**
 * A user's avatar in chat, with the green or grey dot of whether they are
 * online, read from the organization's members by `userId`. No dot for
 * someone who is not an active member. An explicit `online` wins.
 */
export function ChatUserAvatar({
  userId,
  online,
  ...props
}: UserAvatarProps & { userId: string | null | undefined }) {
  const presence = useChatPresence();
  return <UserAvatar {...props} online={online ?? presence(userId)} />;
}
