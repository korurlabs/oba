import { Check, CheckCheck } from "lucide-react-native";
import * as React from "react";
import { View } from "react-native";

import { chatMemberName } from "@/components/chat/chatDisplay";
import {
  chatMessageReceipt,
  type ChatMessageReceipt,
} from "@/components/chat/chatReadReceiptModel";
import { ListRow, ListSection } from "@/components/kazan/List";
import { Icon } from "@/components/ui/icon";
import { useChatMembers } from "@/hooks/queries/chat";
import { useChatReadReceipts } from "@/hooks/queries/chatReadReceipts";
import { useTranslation } from "@/i18n";
import type {
  ChatMemberResponse,
  ChatMessageResponse,
  ChatReadReceiptResponse,
} from "@/lib/schemas/chat";

interface ChatReadReceiptsContextValue {
  channelId: string;
  /** Null for the channel itself. */
  threadId: string | null;
  readers: readonly ChatReadReceiptResponse[] | undefined;
  meId: string | undefined;
}

const ChatReadReceiptsContext = React.createContext<ChatReadReceiptsContextValue | null>(null);

/**
 * Gives the messages of one conversation (the channel, or a thread) their
 * read receipts, from one request for the whole conversation that
 * READ_RECEIPT signals keep current. Only the ticks read it, so a reader who
 * moves re-renders those, never the message rows.
 */
export function ChatReadReceiptsProvider({
  channelId,
  threadId,
  meId,
  children,
}: {
  channelId: string;
  threadId: string | null;
  meId: string | undefined;
  children: React.ReactNode;
}) {
  const readers = useChatReadReceipts(channelId, threadId).data?.readers;
  const value = React.useMemo<ChatReadReceiptsContextValue>(
    () => ({ channelId, threadId, readers, meId }),
    [channelId, threadId, readers, meId]
  );
  return (
    <ChatReadReceiptsContext.Provider value={value}>{children}</ChatReadReceiptsContext.Provider>
  );
}

/**
 * The receipt of one of the reader's own messages from the given readers;
 * null for anyone else's message, a deleted one, and while the readers load.
 */
export function chatOwnMessageReceipt(
  message: ChatMessageResponse,
  readers: readonly ChatReadReceiptResponse[] | undefined,
  meId: string | undefined
): ChatMessageReceipt | null {
  const authorId: string | undefined = message.author?.userId;
  if (!readers || !meId || message.deleted || authorId !== meId) return null;
  return chatMessageReceipt({ id: message.id, createdAt: message.createdAt, authorId }, readers);
}

/**
 * The receipt of a message of the provider's conversation. A message of
 * another conversation (a thread's root, shown above its replies, belongs to
 * the channel) has none here: other readers count for it.
 */
function useChatMessageReceipt(message: ChatMessageResponse): ChatMessageReceipt | null {
  const context = React.useContext(ChatReadReceiptsContext);
  const inConversation: boolean =
    !!context &&
    message.channelId === context.channelId &&
    (message.threadId ?? null) === context.threadId;
  const readers = inConversation ? context?.readers : undefined;
  const meId = context?.meId;
  return React.useMemo(
    () => chatOwnMessageReceipt(message, readers, meId),
    [message, readers, meId]
  );
}

/** "Sent", "Read by 2 of 5" or "Read by everyone". */
export function useChatReceiptLabel(): (receipt: ChatMessageReceipt) => string {
  const { t } = useTranslation();
  return React.useCallback(
    (receipt: ChatMessageReceipt) =>
      receipt.state === "sent"
        ? t("chatReceiptSent")
        : receipt.state === "readByAll"
          ? t("chatReceiptReadByAll")
          : t("chatReceiptReadBy", { read: receipt.readIds.length, total: receipt.total }),
    [t]
  );
}

/**
 * WhatsApp's ticks under the reader's own message: one grey tick once sent,
 * two grey ticks once some readers have read it, two `primary` ticks once all
 * of them have. A screen reader reads the same in words. Nothing for anyone
 * else's message, outside a provider, or while the receipts load.
 */
export function ChatReadReceiptMark({ message }: { message: ChatMessageResponse }) {
  const receipt: ChatMessageReceipt | null = useChatMessageReceipt(message);
  const label = useChatReceiptLabel();
  if (!receipt) return null;
  return (
    <View accessible accessibilityRole="text" accessibilityLabel={label(receipt)}>
      <Icon
        as={receipt.state === "sent" ? Check : CheckCheck}
        size={14}
        className={receipt.state === "readByAll" ? "text-primary" : "text-muted-foreground"}
      />
    </View>
  );
}

/**
 * "Read by X of Y" in the message actions sheet of the reader's own message:
 * a row that unfolds who has read it, then who has not, each with their
 * avatar. Hidden when there is nobody to read it. It reads the receipts the
 * conversation's screen keeps live under the sheet.
 */
export function ChatReadBySection({
  message,
  meId,
}: {
  message: ChatMessageResponse;
  meId: string | undefined;
}) {
  const { t } = useTranslation();
  const label = useChatReceiptLabel();
  const readers = useChatReadReceipts(message.channelId, message.threadId ?? null, false).data
    ?.readers;
  const members: ChatMemberResponse[] | undefined = useChatMembers().data;
  const [open, setOpen] = React.useState<boolean>(false);

  const receipt: ChatMessageReceipt | null = chatOwnMessageReceipt(message, readers, meId);
  const names = React.useMemo(() => {
    const byId = new Map<string, string>();
    for (const member of members ?? []) {
      const name: string = chatMemberName(member);
      if (name) byId.set(member.userId, name);
    }
    return byId;
  }, [members]);
  if (!receipt || receipt.total === 0) return null;
  const nameOf = (userId: string): string => names.get(userId) ?? t("chatUnknownMember");

  return (
    <>
      <ListSection>
        <ListRow
          title={t("chatReceiptReadBy", { read: receipt.readIds.length, total: receipt.total })}
          leading={
            <Icon
              as={CheckCheck}
              size={20}
              className={receipt.state === "readByAll" ? "text-primary" : "text-muted-foreground"}
            />
          }
          accessibilityValue={label(receipt)}
          accessory="chevron"
          onPress={() => setOpen((value) => !value)}
        />
      </ListSection>
      {open && receipt.readIds.length > 0 ? (
        <ListSection header={t("chatReceiptReadHeading")}>
          {receipt.readIds.map((userId) => (
            <ListRow
              key={userId}
              title={nameOf(userId)}
              avatar={{ name: nameOf(userId) }}
              accessory="none"
            />
          ))}
        </ListSection>
      ) : null}
      {open && receipt.unreadIds.length > 0 ? (
        <ListSection header={t("chatReceiptNotReadYet")}>
          {receipt.unreadIds.map((userId) => (
            <ListRow
              key={userId}
              title={nameOf(userId)}
              avatar={{ name: nameOf(userId) }}
              accessory="none"
            />
          ))}
        </ListSection>
      ) : null}
    </>
  );
}
