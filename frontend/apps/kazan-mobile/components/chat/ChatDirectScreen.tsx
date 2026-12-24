import { useQueryClient } from "@tanstack/react-query";
import * as Haptics from "expo-haptics";
import { Stack, useLocalSearchParams, useRouter } from "expo-router";
import { Info, MessageCircleOff } from "lucide-react-native";
import * as React from "react";
import { View } from "react-native";
import { SafeAreaView } from "react-native-safe-area-context";

import { chatAuthorName, chatMemberName } from "@/components/chat/chatDisplay";
import { ChatComposer, type ChatComposerMode } from "@/components/chat/ChatComposer";
import type { ChatJumpTarget } from "@/components/chat/chatFoundModel";
import { TypingLine } from "@/components/chat/ChatListParts";
import { chatOutboxText } from "@/components/chat/chatMentions";
import { chatMessageActions } from "@/components/chat/chatMessageActions";
import {
  ChatMessageList,
  useChatUnreadMarkerAtOpen,
  type ChatUnreadMarker,
} from "@/components/chat/ChatMessageList";
import {
  clearChatScreenRequest,
  useChatScreenRequest,
  type ChatScreenRequest,
} from "@/components/chat/chatScreenRequests";
import { ChatReadReceiptsProvider } from "@/components/chat/ChatReadReceipts";
import { ConnectionBanner } from "@/components/chat/ConnectionBanner";
import { useChatDirectDisplay } from "@/components/chat/useChatDirectDisplay";
import { useKeyboardOverlap } from "@/components/chat/useKeyboardOverlap";
import { EmptyState } from "@/components/kazan/EmptyState";
import { BAR_TITLE_MAX_FONT_SCALE } from "@/components/kazan/stackHeader";
import { IconButton } from "@/components/ui/icon-button";
import { Text } from "@/components/ui/text";
import { toast } from "@/components/ui/toast";
import { useChatMeId } from "@/hooks/queries/chat";
import { chatKeys, findChatMessage } from "@/hooks/queries/chatCache";
import { useChatDirectConversation, useChatDirectMembers } from "@/hooks/queries/chatDirect";
import {
  useEditChatMessage,
  useSendChatMessage,
  useToggleChatReaction,
} from "@/hooks/queries/chatMutations";
import {
  useChatChannelRealtime,
  useChatTypingPublisher,
  useChatTypingUsers,
} from "@/hooks/queries/chatRealtime";
import { useOrganizationRole } from "@/hooks/useOrganizationRole";
import { useTranslation } from "@/i18n";
import { isApiError } from "@/lib/api";
import { useActiveOrganizationId } from "@/lib/organizationStore";
import {
  CHAT_ERROR_CODES,
  ChatDirectKind,
  type ChatAttachmentResponse,
  type ChatDirectConversation,
  type ChatLocalFile,
  type ChatMemberResponse,
  type ChatMessageResponse,
  type ChatReactionSummaryResponse,
} from "@/lib/schemas/chat";

/**
 * A direct message or group chat: the same live message list and composer as
 * a channel (files, photos, `@` its members, `#` tickets, replies, reactions,
 * edits, forwarding from the actions sheet), without threads, which direct
 * conversations do not have. The title is the other person, with whether
 * they are online, or the group's name with its member count, which opens
 * the group's info. A `message` param (a push, a search result) opens it at
 * that message.
 */
export function ChatDirectScreen() {
  const { t } = useTranslation();
  const router = useRouter();
  const queryClient = useQueryClient();
  const orgId: string | null = useActiveOrganizationId();
  const params = useLocalSearchParams<{ channelId: string; message?: string }>();
  const channelId: string = params.channelId ?? "";
  const linkedMessageId: string | null = params.message || null;
  const meId: string | undefined = useChatMeId();
  const role: string | null = useOrganizationRole();
  const conversationQuery = useChatDirectConversation(channelId || null);
  const conversation: ChatDirectConversation | undefined = conversationQuery.data;
  const membersQuery = useChatDirectMembers(channelId || null);
  const members: ChatMemberResponse[] | undefined = membersQuery.data;
  const display = useChatDirectDisplay(meId);
  const { send } = useSendChatMessage();
  const { mutateAsync: editMessage } = useEditChatMessage();
  const { mutate: toggleReaction } = useToggleChatReaction();
  const publishTyping = useChatTypingPublisher(channelId);
  const typing = useChatTypingUsers(channelId);
  const { newMessageCount, clearNewMessageCount } = useChatChannelRealtime(
    channelId,
    typing.onSignal
  );
  const unreadMarker: ChatUnreadMarker | undefined = useChatUnreadMarkerAtOpen(channelId);
  const [mode, setMode] = React.useState<ChatComposerMode | null>(null);
  const { overlap, viewRef, onLayout } = useKeyboardOverlap();
  const request: ChatScreenRequest | null = useChatScreenRequest(channelId);
  const [jumpTarget, setJumpTarget] = React.useState<ChatJumpTarget | null>(null);
  const jumpSeq = React.useRef<number>(0);
  const handledLink = React.useRef<string | null>(null);

  const jumpTo = React.useCallback((messageId: string) => {
    jumpSeq.current += 1;
    setJumpTarget({ messageId, seq: jumpSeq.current });
  }, []);
  const onJumpHandled = React.useCallback(() => setJumpTarget(null), []);

  React.useEffect(() => {
    if (!linkedMessageId) return;
    const link: string = `${channelId}:${linkedMessageId}`;
    if (handledLink.current === link) return;
    handledLink.current = link;
    jumpTo(linkedMessageId);
  }, [channelId, linkedMessageId, jumpTo]);

  // The reader's own messages lead the inbox too; it is read again once they leave.
  React.useEffect(
    () => () => {
      if (orgId) void queryClient.invalidateQueries({ queryKey: chatKeys.directList(orgId) });
    },
    [orgId, queryClient]
  );

  // The actions sheet asks for a reply, an edit or a jump.
  React.useEffect(() => {
    if (!request) return;
    clearChatScreenRequest(request);
    if (request.kind === "jump") {
      jumpTo(request.messageId);
      return;
    }
    if (request.kind !== "reply" && request.kind !== "edit") return;
    const message: ChatMessageResponse | undefined = orgId
      ? findChatMessage(queryClient, orgId, request.messageId)
      : undefined;
    if (!message || message.deleted) {
      toast.error(t("chatMessageGone"));
      return;
    }
    setMode(
      request.kind === "reply"
        ? { type: "reply", message, authorName: chatAuthorName(message, t("chatUnknownMember")) }
        : { type: "edit", message }
    );
  }, [request, orgId, queryClient, t, jumpTo]);

  const onLongPress = React.useCallback(
    (message: ChatMessageResponse) => {
      if (chatMessageActions(message, { meId, role, direct: true }).length === 0) return;
      Haptics.impactAsync(Haptics.ImpactFeedbackStyle.Light).catch((error: unknown) => {
        // Haptics are a courtesy: the sheet opens without them, so the failure is only logged.
        console.warn("[chat] haptics failed", error instanceof Error ? error.message : error);
      });
      router.push({ pathname: "/chat/message-actions", params: { messageId: message.id } });
    },
    [meId, role, router]
  );

  // Stable, so the memoized rows do not render again on every typing or presence signal.
  // The conversation goes along, so Message on the sheet returns here instead of opening it twice.
  const onOpenAuthor = React.useCallback(
    (userId: string) => router.push({ pathname: "/chat/user", params: { userId, channelId } }),
    [router, channelId]
  );

  const onOpenAttachment = React.useCallback(
    (message: ChatMessageResponse, attachment: ChatAttachmentResponse) => {
      router.push({
        pathname: "/chat/image/[attachmentId]",
        params: { attachmentId: attachment.id, messageId: message.id },
      });
    },
    [router]
  );

  const outboxText = React.useCallback(
    (content: string): string => chatOutboxText(content, members ?? [], t("chatUnknownMember")),
    [members, t]
  );

  const onSwipeReply = React.useCallback(
    (message: ChatMessageResponse) => {
      setMode({
        type: "reply",
        message,
        authorName: chatAuthorName(message, t("chatUnknownMember")),
      });
    },
    [t]
  );
  const onReactionPress = React.useCallback(
    (message: ChatMessageResponse, reaction: ChatReactionSummaryResponse) => {
      toggleReaction({ messageId: message.id, emoji: reaction.emoji, add: !reaction.reactedByMe });
    },
    [toggleReaction]
  );

  const typingNames: string[] = React.useMemo(() => {
    const byId = new Map<string, ChatMemberResponse>(
      (members ?? []).map((member) => [member.userId, member])
    );
    return typing.typingUserIds.flatMap((userId) => {
      const member: ChatMemberResponse | undefined = byId.get(userId);
      const name: string = member ? chatMemberName(member) : "";
      return name ? [name] : [];
    });
  }, [members, typing.typingUserIds]);

  const onSend = React.useCallback(
    (content: string, replyToMessageId: string | null, files: ChatLocalFile[]) => {
      send({ content, channelId, threadId: null, replyToMessageId, files });
    },
    [send, channelId]
  );
  const onSaveEdit = React.useCallback(
    async (messageId: string, content: string): Promise<void> => {
      await editMessage({ messageId, content });
    },
    [editMessage]
  );

  const group: boolean = conversation?.kind === ChatDirectKind.GROUP;
  const title: string = conversation ? display.title(conversation) : "";
  const directTexts = React.useMemo(
    () => ({
      emptyTitle: t("chatDirectNoMessagesYet"),
      emptyBody: t("chatDirectSayHi", { name: title }),
      gone: t("chatDirectGone"),
    }),
    [t, title]
  );
  const other: ChatMemberResponse | undefined = group
    ? undefined
    : members?.find((member) => member.userId !== meId);
  const subtitle: string | null = !conversation
    ? null
    : group
      ? t("chatDirectMemberCount", { count: conversation.memberIds.length })
      : other
        ? t(other.online ? "chatUserOnline" : "chatUserOffline")
        : null;

  const header = (
    <Stack.Screen
      options={{
        headerTitle: () =>
          conversation ? (
            <View className="items-center">
              <Text
                maxFontSizeMultiplier={BAR_TITLE_MAX_FONT_SCALE}
                variant="headline"
                numberOfLines={1}
              >
                {title}
              </Text>
              {subtitle ? (
                <Text
                  maxFontSizeMultiplier={BAR_TITLE_MAX_FONT_SCALE}
                  variant="caption"
                  className="text-muted-foreground"
                >
                  {subtitle}
                </Text>
              ) : null}
            </View>
          ) : null,
        headerRight: () =>
          group ? (
            <IconButton
              icon={Info}
              label={t("chatDirectInfo")}
              onPress={() => router.push({ pathname: "/chat/group-info", params: { channelId } })}
            />
          ) : null,
      }}
    />
  );

  // Deleted, left or removed: React Query keeps the last data, so this is checked before it.
  const gone: boolean =
    conversationQuery.isError &&
    isApiError(conversationQuery.error, CHAT_ERROR_CODES.channelNotFound);
  if (gone || !conversation) {
    return (
      <View className="flex-1 justify-center bg-screen">
        {header}
        {gone || conversationQuery.isError ? (
          <EmptyState
            icon={gone ? MessageCircleOff : undefined}
            variant={gone ? undefined : "error"}
            title={t(gone ? "chatDirectGone" : "chatDirectLoadError")}
            onAction={gone ? undefined : () => void conversationQuery.refetch()}
          />
        ) : null}
      </View>
    );
  }

  return (
    <View
      ref={viewRef}
      onLayout={onLayout}
      className="flex-1 bg-screen"
      style={{ paddingBottom: overlap }}
    >
      {header}
      <ConnectionBanner />
      <ChatReadReceiptsProvider channelId={channelId} threadId={null} meId={meId}>
        <ChatMessageList
          key={channelId}
          channelId={channelId}
          unreadMarker={unreadMarker}
          newMessageCount={newMessageCount}
          clearNewMessageCount={clearNewMessageCount}
          onLongPress={onLongPress}
          onSwipeReply={onSwipeReply}
          onReactionPress={onReactionPress}
          onOpenAttachment={onOpenAttachment}
          onOpenAuthor={onOpenAuthor}
          directTexts={directTexts}
          outboxText={outboxText}
          jumpTo={jumpTarget}
          onJumpHandled={onJumpHandled}
        />
      </ChatReadReceiptsProvider>
      <TypingLine names={typingNames} />
      <SafeAreaView edges={overlap > 0 ? [] : ["bottom"]}>
        <ChatComposer
          key={channelId}
          channelName={title}
          placeholder={t(
            group ? "chatDirectComposerPlaceholderGroup" : "chatDirectComposerPlaceholder",
            { name: title }
          )}
          canWrite={role !== "GUEST"}
          mode={mode}
          onCancelMode={() => setMode(null)}
          onSend={onSend}
          onSaveEdit={onSaveEdit}
          onTyping={publishTyping}
          members={members}
          channelPurpose={null}
          membersError={membersQuery.isError}
          onRetryMembers={() => void membersQuery.refetch()}
        />
      </SafeAreaView>
    </View>
  );
}
