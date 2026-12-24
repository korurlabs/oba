"use client";

import { useCallback, useEffect, useRef, useState, type ReactNode, type Ref } from "react";
import { useQueryClient } from "@tanstack/react-query";
import { useSearchParams } from "next/navigation";
import { useSession } from "next-auth/react";
import { useTranslations } from "next-intl";
import {
  AlertCircle,
  Keyboard,
  Loader2,
  Lock,
  LogOut,
  Pencil,
  Plus,
  Settings2,
  Trash2,
  Users,
  X,
} from "lucide-react";
import { usePathname, useRouter } from "@oba/shared/libs/i18n/navigation";
import { Button } from "@oba/ui/sky/button";
import {
  DropdownMenu,
  DropdownMenuContent,
  DropdownMenuItem,
  DropdownMenuSeparator,
  DropdownMenuTrigger,
} from "@oba/ui/sky/dropdown-menu";
import { EmptyState } from "@oba/ui/sky/page-states";
import { firstReadableChatChannel, useChatChannelOrder } from "../hooks/use-chat-channel-order";
import { ChatReadableChannelProvider } from "../hooks/use-chat-channels";
import { useChatOrganizationId } from "../hooks/use-chat-messages";
import { CHAT_KEYS } from "../hooks/query-keys";
import { useChatParams } from "../hooks/use-chat-params";
import { useChatRealtime } from "../hooks/use-chat-realtime";
import { useChatShortcuts } from "../hooks/use-chat-shortcuts";
import { useChatUnreadMarker } from "../hooks/use-mark-read";
import { useTypingUsers } from "../hooks/use-typing-users";
import {
  CHAT_CHANNEL_CONTENT_PARAMS,
  chatChannelPath,
  chatRouteChannel,
  chatRouteHref,
  CHATS_PATH,
  LEGACY_CHANNEL_ID_PARAM,
} from "../lib/chat-route";
import {
  ChatChannelType,
  ChatChannelVisibility,
  type ChatChannelResponse,
  type ChatMessageResponse,
} from "../schemas";
import {
  ChatChannelDeleteDialog,
  ChatChannelDialog,
  ChatChannelLeaveDialog,
  useCanManageChatChannels,
} from "./chat-channel-dialog";
import { ChatChannelMembersDialog } from "./chat-channel-members-dialog";
import { ChatComposer, useChatCanWrite, type ChatComposerHandle } from "./chat-composer";
import { ChatConnectionBanner } from "./chat-connection-banner";
import { ChatMembersPopover } from "./chat-members-popover";
import { ChatMessageActionsProvider } from "./chat-message-actions";
import { ChatReadReceiptsProvider } from "./chat-read-receipts";
import { ChatMessageList, type ChatMessageListHandle } from "./chat-message-list";
import { ChatPinsPopover } from "./chat-pins-popover";
import { ChatReactions } from "./chat-reactions";
import { ChatSearchPanel } from "./chat-search-panel";
import { ChatShortcutsDialog } from "./chat-shortcuts-dialog";
import { ChatThreadList } from "./chat-thread-list";
import { ChatThreadColumn, ChatThreadPanel } from "./chat-thread-panel";
import { ChatThreadSummary } from "./chat-thread-summary";

const NO_TYPING: readonly string[] = [];

/**
 * The chat of the reader's organization: the open channel's messages, read like a chat.
 * The live connection is held here once, so every list below it stays
 * current, whichever channel is open.
 */
export function ChatView() {
  const t = useTranslations("chat");
  const { status: sessionStatus } = useSession();
  const orgId = useChatOrganizationId();

  if (!orgId) {
    return (
      <div className="flex h-full flex-col">
        <ChatHeader />
        {sessionStatus !== "loading" && (
          <div className="p-4">
            <EmptyState
              title={t("list.noOrganization.title")}
              description={t("list.noOrganization.description")}
            />
          </div>
        )}
      </div>
    );
  }

  // Keyed by organization: a switch starts over with that organization's
  // read position and scroll state.
  return <ChatChannel key={orgId} orgId={orgId} />;
}

function ChatHeader({
  channel,
  controls,
  search,
}: {
  /** The open channel; the header reads "Chat" until it is known. */
  channel?: ChatChannelResponse;
  controls?: ReactNode;
  /** A search field that takes the visible place of the channel name. */
  search?: ReactNode;
}) {
  const t = useTranslations("chat.channel");
  const tChannels = useTranslations("chat.channels");

  return (
    <header className="border-border bg-card flex flex-wrap items-center gap-x-3 gap-y-2 border-b px-4 py-3 lg:px-6">
      <div className="flex min-w-0 flex-1 items-center gap-2">
        {/* The header names only the channel. A private channel keeps its lock,
            the one mark that changes who can read what is written here. */}
        {channel?.visibility === ChatChannelVisibility.PRIVATE && (
          <>
            <Lock className="text-muted-foreground h-4 w-4 shrink-0" aria-hidden />
            <span className="sr-only">{tChannels("private")}</span>
          </>
        )}
        {/* The name stays the page heading for screen readers when a search field takes its place. */}
        <h1 className={search ? "sr-only" : "flex min-w-0 text-sm font-semibold"}>
          <span className="truncate">{channel?.name ?? t("title")}</span>
        </h1>
        {/* The topic says what the channel is for; hidden while the search takes the name's place. */}
        {channel?.topic && !search && (
          <p className="text-muted-foreground border-border min-w-0 truncate border-l pl-2 text-xs" title={channel.topic}>
            {channel.topic}
          </p>
        )}
        {search}
      </div>
      {controls}
    </header>
  );
}

/**
 * Which channel the view shows: the one its path names (`/chats/<slug>`).
 * The URL is replaced, query kept, when it is not that channel's own path:
 * on `/chats` with an old `channelId` link, or after an admin renamed the
 * open channel (its slug follows the name). When the path names no channel,
 * names one the reader does not see, or one they cannot read (an admin not
 * on a private channel), the URL is replaced with the first readable channel
 * in the reader's order, and what pointed into the other channel (thread,
 * jump target) is dropped; with no readable channel at all it becomes `/chats`. A channel
 * that answers 404 `KAZ_NOT_015` was lost (the reader was removed, or it
 * became private or was deleted): it is skipped, the list is refetched, and
 * a notice names it.
 */
function useOpenChannel(orgId: string) {
  const queryClient = useQueryClient();
  const router = useRouter();
  const pathname = usePathname();
  const searchParams = useSearchParams();
  const channelsQuery = useChatChannelOrder();
  const { channels, isSuccess, orderKnown } = channelsQuery;
  // The first channel is picked in the reader's saved order, so both must be in.
  const ready = isSuccess && orderKnown;
  const [lostIds, setLostIds] = useState<ReadonlySet<string>>(() => new Set());
  const [lostName, setLostName] = useState<string | null>(null);
  // Channels the reader deletes or leaves here: their 404 is expected and names no loss.
  const removingIdsRef = useRef(new Set<string>());

  const legacyChannelId = pathname === CHATS_PATH ? searchParams.get(LEGACY_CHANNEL_ID_PARAM) : null;
  const routeChannel =
    chatRouteChannel(pathname, channels) ??
    (legacyChannelId ? channels.find((channel) => channel.id === legacyChannelId) : undefined);
  // The channel the path named last: a rename changes its slug, and the view stays on it.
  const [followedId, setFollowedId] = useState(routeChannel?.id);
  if (routeChannel && routeChannel.id !== followedId) setFollowedId(routeChannel.id);
  const current = routeChannel ?? channels.find((channel) => channel.id === followedId);
  // A voice channel holds no messages, so its path is replaced like an unreadable one.
  const readable =
    !!current && current.member && current.type === ChatChannelType.TEXT && !lostIds.has(current.id);
  const fallback =
    ready && !readable ? firstReadableChatChannel(channels, lostIds) : undefined;

  let target: string | undefined;
  if (readable) {
    target = chatRouteHref(chatChannelPath(current), searchParams, [LEGACY_CHANNEL_ID_PARAM]);
  } else if (ready) {
    target = chatRouteHref(fallback ? chatChannelPath(fallback) : CHATS_PATH, searchParams, [
      LEGACY_CHANNEL_ID_PARAM,
      ...CHAT_CHANNEL_CONTENT_PARAMS,
    ]);
  }
  const currentHref = chatRouteHref(pathname, searchParams);

  useEffect(() => {
    if (target === undefined || target === currentHref) return;
    router.replace(target);
  }, [target, currentHref, router]);

  const onChannelLost = useCallback(
    (channelId: string) => {
      setLostIds((ids) => new Set(ids).add(channelId));
      if (!removingIdsRef.current.has(channelId)) {
        setLostName(channels.find((channel) => channel.id === channelId)?.name ?? null);
      }
      void queryClient.invalidateQueries({ queryKey: CHAT_KEYS.channels(orgId) });
    },
    [channels, orgId, queryClient],
  );
  const dismissLost = useCallback(() => setLostName(null), []);
  const onRemoving = useCallback((channelId: string) => removingIdsRef.current.add(channelId), []);
  const onRemoveFailed = useCallback((channelId: string) => removingIdsRef.current.delete(channelId), []);

  return {
    channelsQuery,
    channel: readable ? current : undefined,
    /** The channels loaded and none of them can be read. */
    noChannel: ready && !readable && !fallback,
    lostName,
    onChannelLost,
    onRemoving,
    onRemoveFailed,
    dismissLost,
  };
}

function ChatChannel({ orgId }: { orgId: string }) {
  const t = useTranslations("chat.channel");
  const tChannels = useTranslations("chat.channels");
  const tComposer = useTranslations("chat.composer");
  const tList = useTranslations("chat.list");
  const [{ thread, jump, q, threadMessage }, setParams] = useChatParams();
  const { channelsQuery, channel, noChannel, lostName, onChannelLost, onRemoving, onRemoveFailed, dismissLost } =
    useOpenChannel(orgId);
  const channelId = channel?.id;
  const { onSignal, typingUserIds } = useTypingUsers();
  const { channelNewMessageCount, threadNewMessageCount, clearNewMessageCount } = useChatRealtime({
    threadId: thread,
    onSignal,
  });
  const canWrite = useChatCanWrite();
  const [replyTo, setReplyTo] = useState<ChatMessageResponse | null>(null);
  const [editing, setEditing] = useState<ChatMessageResponse | null>(null);
  // A thread being started on a message; it has no ID, so it is not in the URL.
  const [threadDraft, setThreadDraft] = useState<ChatMessageResponse | null>(null);
  // The thread was just created here: its composer takes the caret.
  const [focusThreadComposer, setFocusThreadComposer] = useState(false);
  // A search in the URL (a reload, a shared link) opens with its results shown.
  const [searchOpen, setSearchOpen] = useState(() => !!q);
  // A message of a thread to show once its panel has the thread; not kept in the URL, as `jump` is the channel's.
  const [threadJump, setThreadJump] = useState<string | null>(null);
  const [shortcutsOpen, setShortcutsOpen] = useState(false);

  const rootRef = useRef<HTMLDivElement>(null);
  const channelListRef = useRef<ChatMessageListHandle>(null);
  const channelComposerRef = useRef<ChatComposerHandle>(null);
  const threadListRef = useRef<ChatMessageListHandle>(null);
  const threadComposerRef = useRef<ChatComposerHandle>(null);

  // A reply, an edit or a thread draft belongs to the channel it was started in.
  const [stateChannelId, setStateChannelId] = useState(channelId);
  if (stateChannelId !== channelId) {
    setStateChannelId(channelId);
    setReplyTo(null);
    setEditing(null);
    setThreadDraft(null);
  }
  const lostOpenChannel = useCallback(() => {
    if (channelId) onChannelLost(channelId);
  }, [channelId, onChannelLost]);

  const onNewestShown = useCallback(() => clearNewMessageCount(null), [clearNewMessageCount]);
  const onJumpConsumed = useCallback(() => void setParams({ jump: null }), [setParams]);
  const cancelReply = useCallback(() => setReplyTo(null), []);
  const finishEdit = useCallback(() => setEditing(null), []);
  // A reply ends an edit in progress; an edit keeps the reply, which comes back with the draft.
  const replyInChannel = useCallback((message: ChatMessageResponse) => {
    setEditing(null);
    setReplyTo(message);
  }, []);
  const focusChannelComposer = useCallback(() => channelComposerRef.current?.focus(), []);
  const editLastInChannel = useCallback((): boolean => {
    const message = channelListRef.current?.lastOwnEditable();
    if (!message) return false;
    setEditing(message);
    return true;
  }, []);
  // Escape with nothing to cancel: the reader is done reading.
  const showNewestInChannel = useCallback((): boolean => {
    channelListRef.current?.showNewest();
    return true;
  }, []);

  // ── Threads ──

  const openThread = useCallback(
    (threadId: string, options?: { focus?: boolean }) => {
      setThreadDraft(null);
      setThreadJump(null);
      setFocusThreadComposer(!!options?.focus);
      void setParams({ thread: threadId });
    },
    [setParams],
  );

  // Replaced, not pushed: Back after closing goes where the reader came from, not into the thread again.
  const closeThread = useCallback(() => {
    setThreadDraft(null);
    setThreadJump(null);
    void setParams({ thread: null }, { history: "replace" });
  }, [setParams]);

  /**
   * Opens the thread of a message, or starts one: a message with a thread
   * opens it; any other message opens the draft with a title prefilled from
   * the message, and creating it opens the new thread, or the existing one
   * when someone else started it first (409). A message inside a thread
   * cannot start one.
   */
  const openThreadFor = useCallback(
    (message: ChatMessageResponse) => {
      if (message.thread) {
        openThread(message.thread.threadId);
        return;
      }
      if (message.threadId || message.deleted) return;
      setThreadDraft(message);
      if (thread) void setParams({ thread: null }, { history: "replace" });
    },
    [openThread, setParams, thread],
  );

  const jumpInChannel = useCallback((messageId: string) => void setParams({ jump: messageId }), [setParams]);

  /** Shows a found or pinned message: a thread message in its thread's panel, any other in the channel. */
  const jumpToMessage = useCallback(
    (message: ChatMessageResponse) => {
      if (message.threadId) {
        openThread(message.threadId);
        setThreadJump(message.id);
        return;
      }
      jumpInChannel(message.id);
    },
    [jumpInChannel, openThread],
  );
  const onThreadJumpConsumed = useCallback(() => setThreadJump(null), []);

  // A link to a thread message (`thread` and `threadMessage`): the panel shows it once, then the URL drops it.
  useEffect(() => {
    if (!threadMessage) return;
    setThreadJump(threadMessage);
    void setParams({ threadMessage: null }, { history: "replace" });
  }, [threadMessage, setParams]);

  const openSearch = useCallback(() => setSearchOpen(true), []);
  const openShortcuts = useCallback(() => setShortcutsOpen(true), []);
  useChatShortcuts({
    rootRef,
    channelList: channelListRef,
    channelComposer: channelComposerRef,
    threadList: threadListRef,
    threadComposer: threadComposerRef,
    onSearch: openSearch,
    onShortcuts: openShortcuts,
  });
  const onThreadNewestShown = useCallback(
    () => (thread ? clearNewMessageCount(thread) : undefined),
    [clearNewMessageCount, thread],
  );

  // A deleted thread root keeps only its summary, so the thread stays reachable.
  const renderFooter = useCallback(
    (message: ChatMessageResponse) => (
      <>
        {!message.deleted && <ChatReactions message={message} canReact={canWrite} />}
        {message.thread && (
          <ChatThreadSummary
            thread={message.thread}
            users={message.users}
            active={message.thread.threadId === thread}
            onOpen={openThread}
          />
        )}
      </>
    ),
    [canWrite, openThread, thread],
  );

  return (
    // Every write in the chat goes to the channel the reader can read, not to the URL's.
    <ChatReadableChannelProvider value={channel?.id}>
      {/*
        Focusable, so a click anywhere in the chat puts focus inside it and Mod+F opens its search;
        never a Tab stop, so it shows no focus ring.
      */}
      <div
        ref={rootRef}
        tabIndex={-1}
        className="flex h-full flex-col outline-none focus-visible:ring-0 focus-visible:ring-offset-0"
      >
        <ChatHeader
          channel={channel}
          controls={
            <>
              {channel && (
                <>
                  <ChatThreadList activeThreadId={thread} onOpen={openThread} />
                  <ChatPinsPopover onJump={jumpToMessage} />
                  <ChatMembersPopover channel={channel} />
                  <ChatSearchPanel open={searchOpen} onOpenChange={setSearchOpen} onJump={jumpToMessage} />
                </>
              )}
              <ChannelMenu
                channel={channel}
                onRemoving={onRemoving}
                onRemoveFailed={onRemoveFailed}
                onShortcuts={openShortcuts}
              />
            </>
          }
        />
        <ChatConnectionBanner />
        {lostName && (
          <div
            role="status"
            className="border-border bg-muted/50 flex items-center gap-2 border-b px-4 py-2 text-sm lg:px-6"
          >
            <Lock className="text-muted-foreground h-4 w-4 shrink-0" aria-hidden />
            <span className="text-foreground min-w-0 flex-1">{tChannels("lost.notice", { name: lostName })}</span>
            <Button variant="ghost" size="icon-sm" aria-label={tChannels("lost.dismiss")} onClick={dismissLost}>
              <X className="h-4 w-4" />
            </Button>
          </div>
        )}
        {channelsQuery.isError ? (
          <div role="alert" className="flex flex-1 flex-col items-center justify-center p-6 text-center">
            <AlertCircle className="text-destructive h-8 w-8" />
            <p className="text-foreground mt-3 text-sm font-medium">{tChannels("loadError")}</p>
            {channelsQuery.error?.message && (
              <p className="text-muted-foreground mt-1 max-w-md text-xs">{channelsQuery.error.message}</p>
            )}
            <Button
              variant="outline"
              className="mt-4"
              disabled={channelsQuery.isFetching}
              onClick={() => void channelsQuery.refetch()}
            >
              {tChannels("retry")}
            </Button>
          </div>
        ) : noChannel ? (
          <div className="p-4">
            <EmptyState title={tChannels("none.title")} description={tChannels("none.description")} />
          </div>
        ) : (
          <div className="flex min-h-0 flex-1">
            <div className="flex min-w-0 flex-1 flex-col">
              <ChatMessageActionsProvider
                onReply={replyInChannel}
                onEdit={setEditing}
                onOpenThread={openThreadFor}
                onFocusComposer={focusChannelComposer}
              >
                {/*
                  Keyed by channel: another channel opens at its own read position and scroll state.
                  Shown only for a channel the reader can read, so a link to any other channel fetches
                  nothing before the URL is replaced with a readable one.
                */}
                {channel ? (
                  <ChatReadReceiptsProvider channelId={channel.id} threadId={null}>
                    <ChannelMessageList
                      key={channel.id}
                      channelId={channel.id}
                      listRef={channelListRef}
                      label={t("logLabelNamed", { name: channel.name })}
                      jumpTo={jump}
                      onJumpConsumed={onJumpConsumed}
                      newMessageCount={channelNewMessageCount}
                      onNewestShown={onNewestShown}
                      renderFooter={renderFooter}
                      onChannelLost={lostOpenChannel}
                    />
                  </ChatReadReceiptsProvider>
                ) : (
                  <div className="flex flex-1 flex-col items-center justify-center">
                    <Loader2 className="text-muted-foreground h-8 w-8 animate-spin" />
                    <p className="text-muted-foreground mt-3 text-sm">{tList("loading")}</p>
                  </div>
                )}
              </ChatMessageActionsProvider>
              {/* Below the list, so the newest message stays right above the composer. */}
              <ChatComposer
                ref={channelComposerRef}
                threadId={null}
                placeholder={
                  channel ? tComposer("placeholderChannel", { name: channel.name }) : tComposer("placeholder")
                }
                replyTo={replyTo}
                onCancelReply={cancelReply}
                editing={editing}
                onEditDone={finishEdit}
                onEditLast={editLastInChannel}
                onIdleEscape={showNewestInChannel}
                typingUserIds={typingUserIds(null)}
              />
            </div>
            <ChatThreadColumn open={!!thread || !!threadDraft} onClose={closeThread}>
              <ChatThreadPanel
                threadId={thread}
                draftRoot={threadDraft}
                focusComposer={focusThreadComposer}
                onClose={closeThread}
                onOpenThread={openThread}
                onJumpToChannelMessage={jumpInChannel}
                typingUserIds={thread ? typingUserIds(thread) : NO_TYPING}
                newMessageCount={threadNewMessageCount}
                onNewestShown={onThreadNewestShown}
                jumpTo={threadJump}
                onJumpConsumed={onThreadJumpConsumed}
                listRef={threadListRef}
                composerRef={threadComposerRef}
              />
            </ChatThreadColumn>
          </div>
        )}
        <ChatShortcutsDialog open={shortcutsOpen} onOpenChange={setShortcutsOpen} />
      </div>
    </ChatReadableChannelProvider>
  );
}

interface ChannelMessageListProps {
  channelId: string | undefined;
  listRef: Ref<ChatMessageListHandle>;
  label: string;
  jumpTo: string | null;
  onJumpConsumed: () => void;
  newMessageCount: number;
  onNewestShown: () => void;
  renderFooter: (message: ChatMessageResponse) => ReactNode;
  onChannelLost: () => void;
}

/** The open channel's messages, opened at the read position the reader found in that channel. */
function ChannelMessageList({ channelId, listRef, ...props }: ChannelMessageListProps) {
  const { marker, clearMarker } = useChatUnreadMarker(channelId, null);
  return <ChatMessageList ref={listRef} threadId={null} unreadMarker={marker} onSent={clearMarker} {...props} />;
}

/**
 * The channel header's settings: create, change and delete a channel and
 * manage a private channel's members for OWNER and ADMIN; leaving a private
 * channel for any of its members. Hidden when the reader can do none of these.
 */
function ChannelMenu({
  channel,
  onRemoving,
  onRemoveFailed,
  onShortcuts,
}: {
  channel: ChatChannelResponse | undefined;
  /** Called as the reader deletes or leaves the channel, whose next read is then expected to be 404. */
  onRemoving: (channelId: string) => void;
  /** Called when that delete or leave fails, so the channel's 404 is unexpected again. */
  onRemoveFailed: (channelId: string) => void;
  /** Opens the keyboard shortcuts (also Mod+/), which every reader can see, so the menu is always there. */
  onShortcuts: () => void;
}) {
  const t = useTranslations("chat.channels");
  const tShortcuts = useTranslations("chat.shortcuts");
  const router = useRouter();
  const canManage = useCanManageChatChannels();
  const [dialog, setDialog] = useState<"create" | "change" | null>(null);
  const [membersOpen, setMembersOpen] = useState(false);
  const [deleteOpen, setDeleteOpen] = useState(false);
  const [leaveOpen, setLeaveOpen] = useState(false);

  const isPrivate = channel?.visibility === ChatChannelVisibility.PRIVATE;
  const canLeave = isPrivate && !!channel?.member;

  return (
    <>
      <DropdownMenu>
        <DropdownMenuTrigger asChild>
          <Button variant="outline" size="icon-sm" className="border-border" aria-label={t("menu")} title={t("menu")}>
            <Settings2 className="h-3.5 w-3.5" />
          </Button>
        </DropdownMenuTrigger>
        <DropdownMenuContent align="end" className="w-52">
          {canManage && (
            <DropdownMenuItem onClick={() => setDialog("create")}>
              <Plus className="h-3.5 w-3.5" />
              {t("new")}
            </DropdownMenuItem>
          )}
          {canManage && channel && (
            <DropdownMenuItem onClick={() => setDialog("change")}>
              <Pencil className="h-3.5 w-3.5" />
              {t("change")}
            </DropdownMenuItem>
          )}
          {canManage && isPrivate && (
            <DropdownMenuItem onClick={() => setMembersOpen(true)}>
              <Users className="h-3.5 w-3.5" />
              {t("manageMembers")}
            </DropdownMenuItem>
          )}
          <DropdownMenuItem onClick={onShortcuts}>
            <Keyboard className="h-3.5 w-3.5" />
            {tShortcuts("button")}
          </DropdownMenuItem>
          {channel && (canLeave || canManage) && <DropdownMenuSeparator />}
          {canLeave && (
            <DropdownMenuItem onClick={() => setLeaveOpen(true)}>
              <LogOut className="h-3.5 w-3.5" />
              {t("leaveChannel")}
            </DropdownMenuItem>
          )}
          {canManage && channel && (
            <DropdownMenuItem variant="destructive" onClick={() => setDeleteOpen(true)}>
              <Trash2 className="h-3.5 w-3.5" />
              {t("deleteChannel")}
            </DropdownMenuItem>
          )}
        </DropdownMenuContent>
      </DropdownMenu>
      {canManage && (
        <>
          <ChatChannelDialog
            open={dialog !== null}
            onOpenChange={(open) => !open && setDialog(null)}
            channel={dialog === "change" ? channel : undefined}
            onCreated={(created) => router.push(chatChannelPath(created))}
          />
          <ChatChannelMembersDialog channel={membersOpen ? (channel ?? null) : null} onClose={() => setMembersOpen(false)} />
          <ChatChannelDeleteDialog
            channel={deleteOpen ? (channel ?? null) : null}
            onClose={() => setDeleteOpen(false)}
            onRemoving={onRemoving}
            onRemoveFailed={onRemoveFailed}
          />
        </>
      )}
      <ChatChannelLeaveDialog
        channel={leaveOpen ? (channel ?? null) : null}
        onClose={() => setLeaveOpen(false)}
        onRemoving={onRemoving}
        onRemoveFailed={onRemoveFailed}
      />
    </>
  );
}
