import * as React from "react";

import { chatDirectOthers, chatDirectTitle, chatUserName } from "@/components/chat/chatDirectModel";
import { useTranslation } from "@/i18n";
import type { ChatDirectConversation } from "@/lib/schemas/chat";

export interface ChatDirectDisplay {
  /** The other person of a direct message, the group's name, or its first members. */
  title: (conversation: ChatDirectConversation) => string;
  /** The people to show as the conversation's avatar: the other person, or the group's others. */
  people: (conversation: ChatDirectConversation) => { userId: string; name: string }[];
}

/** Titles and avatars of the reader's direct conversations, in the reader's language. */
export function useChatDirectDisplay(meId: string | undefined): ChatDirectDisplay {
  const { t } = useTranslation();
  return React.useMemo(() => {
    const unknownMember: string = t("chatUnknownMember");
    const labels = {
      unknownMember,
      more: (names: string, count: number) => t("chatDirectTitleMore", { names, count }),
      emptyGroup: t("chatDirectEmptyGroup"),
    };
    return {
      title: (conversation: ChatDirectConversation) => chatDirectTitle(conversation, meId, labels),
      people: (conversation: ChatDirectConversation) =>
        chatDirectOthers(conversation, meId).map((id) => ({
          userId: id,
          name: chatUserName(conversation.users[id]) || unknownMember,
        })),
    };
  }, [meId, t]);
}
