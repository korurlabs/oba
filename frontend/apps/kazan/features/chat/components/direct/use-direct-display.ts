"use client";

import { useCallback } from "react";
import { useTranslations } from "next-intl";
import type { UserAvatarUser } from "@/components/ui/user-avatar";
import { chatDirectOthers, chatDirectTitle } from "../../lib/chat-direct";
import type { ChatDirectConversationResponse } from "../../schemas";
import { useChatPresence } from "../../hooks/use-chat-presence";

/** Titles and avatars of conversations, for the reader. */
export function useChatDirectDisplay(meId: string | undefined) {
  const t = useTranslations("chat.direct");
  const title = useCallback(
    (conversation: ChatDirectConversationResponse) =>
      chatDirectTitle(conversation, meId, {
        unknownMember: t("unknownMember"),
        more: (names, count) => t("titleMore", { names, count }),
        emptyGroup: t("emptyGroup"),
      }),
    [meId, t],
  );
  const presence = useChatPresence();
  /** The avatars of the other members, longest-standing first, each with whether they are online. */
  const avatars = useCallback(
    (conversation: ChatDirectConversationResponse): UserAvatarUser[] =>
      chatDirectOthers(conversation, meId).map((id) => {
        const user = conversation.users[id];
        return {
          firstName: user?.firstName ?? undefined,
          lastName: user?.lastName ?? undefined,
          email: user?.email ?? undefined,
          online: presence(id),
        };
      }),
    [meId, presence],
  );
  return { title, avatars };
}
