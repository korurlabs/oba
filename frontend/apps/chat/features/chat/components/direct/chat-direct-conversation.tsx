"use client";

import { useCallback, useRef, useState } from "react";
import { useQueryClient } from "@tanstack/react-query";
import { useTranslations } from "next-intl";
import { AlertCircle, Info, Loader2 } from "lucide-react";
import { Button } from "@oba/ui/sky/button";
import { EmptyState } from "@oba/ui/sky/page-states";
import { UserAvatar, UserAvatarStack } from "@/components/ui/user-avatar";
import { ChatReadableChannelProvider } from "../../hooks/use-chat-channels";
import { useChatDirectConversation, useChatDirectGone } from "../../hooks/use-chat-direct";
import { CHAT_KEYS } from "../../hooks/query-keys";
import { useChatMeId, useChatOrganizationId } from "../../hooks/use-chat-messages";
import { useChatRealtime } from "../../hooks/use-chat-realtime";
import { useChatUnreadMarker } from "../../hooks/use-mark-read";
import { useTypingUsers } from "../../hooks/use-typing-users";
import { chatDirectPanel } from "../../lib/chat-direct-panel";
import { ChatDirectKind, type ChatMessageResponse, type ChatSignal } from "../../schemas";
import { ChatComposer, useChatCanWrite, type ChatComposerHandle } from "../chat-composer";
import { ChatConnectionBanner } from "../chat-connection-banner";
import { ChatMessageActionsProvider } from "../chat-message-actions";
import { ChatMessageList, type ChatMessageListHandle } from "../chat-message-list";
import { ChatReactions } from "../chat-reactions";
import { ChatReadReceiptsProvider } from "../chat-read-receipts";
import { ChatThreadPanel } from "../chat-thread-panel";
import { ChatThreadSummary } from "../chat-thread-summary";
import { ChatDirectHeader } from "./chat-direct-header";
import { useChatDirectDisplay } from "./use-direct-display";

/**
 * One direct message or group chat in the panel: the same message list,
 * composer and actions as a channel (files, pasted images, `@` mentions of
 * its members, `#` tickets, replies, reactions, edits). No thread can be
 * started here, but a group chat that was a private channel keeps the
 * threads it had: their summaries open the thread in place of the
 * conversation, to read and reply. Its channel topic is followed while it is
 * open, so new messages, edits, reactions and typing arrive live, and it is
 * marked read as its newest messages show.
 */
export function ChatDirectConversation({
  channelId,
  jumpTo = null,
  onJumpConsumed,
  onBack = () => chatDirectPanel.inbox(),
  onClose,
}: {
  channelId: string;
  /** A message to open at, from a search; null opens at the newest or the unread divider. */
  jumpTo?: string | null;
  /** Called once the message list handled `jumpTo`, so the same message can be asked for again. */
  onJumpConsumed?: () => void;
  /** Back to the list; the panel's inbox by default, none on the conversation's own page. */
  onBack?: (() => void) | null;
  onClose: () => void;
}) {
  const t = useTranslations("chat.direct");
  const meId = useChatMeId();
  const { data: conversation, isPending, isError, error, refetch, isFetching } = useChatDirectConversation(channelId);
  // Deleted, left or removed: React Query keeps the last data, so this is checked before it.
  const gone = useChatDirectGone(channelId, isError, error);
  const display = useChatDirectDisplay(meId);
  const canWrite = useChatCanWrite();

  const queryClient = useQueryClient();
  const orgId = useChatOrganizationId();
  const { onSignal: onTypingSignal, typingUserIds } = useTypingUsers(channelId);
  // A new message here leads the inbox now; the sender hears of it only through this topic.
  const onSignal = useCallback(
    (signal: ChatSignal, signalChannelId: string) => {
      onTypingSignal(signal, signalChannelId);
      if (orgId && (signal.type === "MESSAGE_CREATED" || signal.type === "MESSAGE_DELETED")) {
        void queryClient.invalidateQueries({ queryKey: CHAT_KEYS.directList(orgId) });
      }
    },
    [onTypingSignal, orgId, queryClient],
  );
  const [threadId, setThreadId] = useState<string | null>(null);
  // A message to show is in the conversation, which an open thread would cover.
  const [requestedJump, setRequestedJump] = useState(jumpTo);
  if (requestedJump !== jumpTo) {
    setRequestedJump(jumpTo);
    if (jumpTo) setThreadId(null);
  }
  const { channelNewMessageCount, threadNewMessageCount, clearNewMessageCount } = useChatRealtime({
    channelId,
    threadId,
    onSignal,
  });
  const { marker, clearMarker } = useChatUnreadMarker(channelId, null);
  const [replyTo, setReplyTo] = useState<ChatMessageResponse | null>(null);
  const [editing, setEditing] = useState<ChatMessageResponse | null>(null);
  const listRef = useRef<ChatMessageListHandle>(null);
  const composerRef = useRef<ChatComposerHandle>(null);

  const reply = useCallback((message: ChatMessageResponse) => {
    setEditing(null);
    setReplyTo(message);
  }, []);
  const focusComposer = useCallback(() => composerRef.current?.focus(), []);
  const onNewestShown = useCallback(() => clearNewMessageCount(null), [clearNewMessageCount]);
  const closeThread = useCallback(() => setThreadId(null), []);
  const onThreadNewestShown = useCallback(
    () => (threadId ? clearNewMessageCount(threadId) : undefined),
    [clearNewMessageCount, threadId],
  );
  const editLast = useCallback((): boolean => {
    const message = listRef.current?.lastOwnEditable();
    if (!message) return false;
    setEditing(message);
    return true;
  }, []);
  // A deleted thread root keeps only its summary, so the thread stays reachable.
  const renderFooter = useCallback(
    (message: ChatMessageResponse) => (
      <>
        {!message.deleted && !message.systemEvent && <ChatReactions message={message} canReact={canWrite} />}
        {message.thread && (
          <ChatThreadSummary
            thread={message.thread}
            users={message.users}
            active={message.thread.threadId === threadId}
            onOpen={setThreadId}
          />
        )}
      </>
    ),
    [canWrite, threadId],
  );

  const back = onBack ?? undefined;

  if (gone || !conversation) {
    return (
      <>
        <ChatDirectHeader title={t("title")} onBack={back} onClose={onClose} />
        {isPending && !gone ? (
          <div className="text-muted-foreground flex flex-1 items-center justify-center gap-2 text-xs">
            <Loader2 className="h-4 w-4 animate-spin" />
            {t("loading")}
          </div>
        ) : (
          <div role="alert" className="flex flex-1 flex-col items-center justify-center gap-2 p-6 text-center">
            <AlertCircle className="text-destructive h-6 w-6" />
            <p className="text-foreground text-sm">{gone ? t("gone") : t("loadError")}</p>
            {back && (
              <Button variant="outline" size="sm" onClick={back}>
                {t("backToInbox")}
              </Button>
            )}
            {!back && !gone && (
              <Button variant="outline" size="sm" disabled={isFetching} onClick={() => void refetch()}>
                {t("retry")}
              </Button>
            )}
          </div>
        )}
      </>
    );
  }

  const group = conversation.kind === ChatDirectKind.GROUP;
  const title = display.title(conversation);
  const avatars = display.avatars(conversation);

  return (
    // Every write goes to this conversation, which no route names.
    <ChatReadableChannelProvider value={conversation.id}>
      <ChatDirectHeader
        title={title}
        subtitle={group ? t("memberCount", { count: conversation.memberIds.length }) : undefined}
        onBack={back}
        onClose={onClose}
        leading={
          group ? (
            <UserAvatarStack users={avatars} max={2} total={avatars.length} size="sm" />
          ) : (
            <UserAvatar user={avatars[0] ?? {}} size="sm" showName={false} />
          )
        }
        actions={
          group ? (
            <Button
              variant="ghost"
              size="icon-sm"
              onClick={() => chatDirectPanel.show({ kind: "info", id: conversation.id })}
              aria-label={t("info")}
              title={t("info")}
            >
              <Info />
            </Button>
          ) : undefined
        }
      />
      <ChatConnectionBanner />
      {threadId ? (
        <div className="flex min-h-0 flex-1 flex-col">
          <ChatThreadPanel
            threadId={threadId}
            draftRoot={null}
            focusComposer={false}
            onClose={closeThread}
            onOpenThread={setThreadId}
            onJumpToChannelMessage={closeThread}
            typingUserIds={typingUserIds(threadId)}
            newMessageCount={threadNewMessageCount}
            onNewestShown={onThreadNewestShown}
          />
        </div>
      ) : (
        <>
          <div className="flex min-h-0 flex-1 flex-col">
            {/* No onOpenThread: no thread can be started in a direct conversation. */}
            {/* Ticks and "Read by" as in a channel: a direct message reads as WhatsApp's one-to-one. */}
            <ChatReadReceiptsProvider channelId={conversation.id} threadId={null}>
              <ChatMessageActionsProvider onReply={reply} onEdit={setEditing} onFocusComposer={focusComposer}>
                <ChatMessageList
                  ref={listRef}
                  threadId={null}
                  jumpTo={jumpTo}
                  onJumpConsumed={onJumpConsumed}
                  label={t("logLabel", { title })}
                  startLabel={t("start")}
                  unreadMarker={marker}
                  onSent={clearMarker}
                  newMessageCount={channelNewMessageCount}
                  onNewestShown={onNewestShown}
                  renderFooter={renderFooter}
                  emptyState={
                    <EmptyState title={t("noMessagesYet")} description={t("sayHi", { name: title })} />
                  }
                />
              </ChatMessageActionsProvider>
            </ChatReadReceiptsProvider>
          </div>
          <ChatComposer
            ref={composerRef}
            threadId={null}
            placeholder={group ? t("composerPlaceholderGroup", { name: title }) : t("composerPlaceholder", { name: title })}
            replyTo={replyTo}
            onCancelReply={() => setReplyTo(null)}
            editing={editing}
            onEditDone={() => setEditing(null)}
            onEditLast={editLast}
            typingUserIds={typingUserIds(null)}
            autoFocus
          />
        </>
      )}
    </ChatReadableChannelProvider>
  );
}
