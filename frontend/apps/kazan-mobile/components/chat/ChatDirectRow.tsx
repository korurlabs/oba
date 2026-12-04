import * as React from "react";

import { chatMessageSnippet } from "@/components/chat/chatDisplay";
import { chatSystemKey, chatSystemText, chatUserName } from "@/components/chat/chatDirectModel";
import type { ChatDirectDisplay } from "@/components/chat/useChatDirectDisplay";
import { ListRow } from "@/components/kazan/List";
import { AvatarStack } from "@/components/ui/avatar";
import { useDates } from "@/hooks/useDates";
import { useTranslation } from "@/i18n";
import { ChatDirectKind, type ChatDirectConversation } from "@/lib/schemas/chat";
import { useChatPresence } from "@/hooks/queries/chat";

/** How long a conversation's preview line gets before it is cut. */
const PREVIEW_MAX = 120;

/**
 * One direct message or group chat in a list: who (the other person, or the
 * group's avatars), the newest message ("You: …" for the reader's own, the
 * sender in a group, a group's change in words), when, and the unread count.
 */
export function ChatDirectRow({
  conversation,
  display,
  meId,
  unread,
  onPress,
}: {
  conversation: ChatDirectConversation;
  display: ChatDirectDisplay;
  meId: string | undefined;
  unread: number;
  onPress: () => void;
}) {
  const { t } = useTranslation();
  const dates = useDates();
  const group: boolean = conversation.kind === ChatDirectKind.GROUP;
  const title: string = display.title(conversation);
  const presence = useChatPresence();
  const people = display
    .people(conversation)
    .map((person) => ({ ...person, online: presence(person.userId) }));
  const last = conversation.lastMessage;
  const unknown: string = t("chatUnknownMember");

  const preview: string = (() => {
    if (!last) return t("chatDirectNoMessagesYet");
    const system = chatSystemText(last, meId, unknown, t("chatSystemYou"));
    if (system) return t(chatSystemKey(system), system.values);
    const text: string =
      chatMessageSnippet(last, unknown, PREVIEW_MAX) || t("chatDirectAttachment");
    if (last.author?.userId === meId) return t("chatDirectPreviewMine", { text });
    if (group) {
      return t("chatDirectPreviewFrom", {
        name: chatUserName(last.author ?? undefined) || unknown,
        text,
      });
    }
    return text;
  })();

  return (
    <ListRow
      title={title}
      subtitle={preview}
      leading={
        group ? <AvatarStack people={people} max={2} total={people.length} size="sm" /> : undefined
      }
      avatar={group ? undefined : { name: people[0]?.name ?? title, online: people[0]?.online }}
      value={dates.timestamp(conversation.lastActivityAt) ?? undefined}
      badge={unread}
      unread={unread > 0}
      accessibilityValue={unread > 0 ? t("chatHomeUnreadMessages", { count: unread }) : undefined}
      onPress={onPress}
    />
  );
}
