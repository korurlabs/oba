"use client";

import { useCallback, useEffect, useRef, useState, type ReactNode, type Ref } from "react";
import { flushSync } from "react-dom";
import { useQueryClient } from "@tanstack/react-query";
import { useSearchParams } from "next/navigation";
import { useSession } from "next-auth/react";
import { useTranslations } from "next-intl";
import {
  AlertCircle,
  Keyboard,
  Loader2,
  Lock,
  Pencil,
  Pin,
  Plus,
  Search,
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
import { useIsMobile } from "@oba/ui/hooks/use-mobile";
import { ChatReadableChannelProvider, useChatChannels } from "../hooks/use-chat-channels";
import { useChatOrganizationId } from "../hooks/use-chat-messages";
import { CHAT_KEYS } from "../hooks/query-keys";
import { useChatParams } from "../hooks/use-chat-params";
import { useChatRealtime } from "../hooks/use-chat-realtime";
import { useChatSidePanel, type ChatSidePanelKind } from "../hooks/use-chat-side-panel";
import { useChatShortcuts } from "../hooks/use-chat-shortcuts";
import { useChatUnreadMarker } from "../hooks/use-mark-read";
import { useTypingUsers } from "../hooks/use-typing-users";
import {
  CHAT_CHANNEL_CONTENT_PARAMS,
  chatChannelPath,
  chatRouteChannel,
  chatRouteHref,
  CHATS_PATH,
  firstReadableChatChannel,
  LEGACY_CHANNEL_ID_PARAM,
} from "../lib/chat-route";
import { ChatChannelType, type ChatChannelResponse, type ChatMessageResponse } from "../schemas";
import { ChatChannelDeleteDialog, ChatChannelDialog, useCanManageChatChannels } from "./chat-channel-dialog";
import { ChatComposer, useChatCanWrite, type ChatComposerHandle } from "./chat-composer";
import { ChatConnectionBanner } from "./chat-connection-banner";
import { ChatMembersPanel } from "./chat-members-panel";
import { ChatMessageActionsProvider } from "./chat-message-actions";
import { ChatReadReceiptsProvider } from "./chat-read-receipts";
import { ChatMessageList, type ChatMessageListHandle } from "./chat-message-list";
import { ChatPaneHeader, ChatPanelButton, chatToolButtonClass } from "./chat-pane-header";
import { ChatPinsPanel } from "./chat-pins-panel";
import { ChatReactions } from "./chat-reactions";
import { ChatSearchField, ChatSearchPanel, focusChatSearchResults } from "./chat-search-panel";
import { ChatShortcutsDialog } from "./chat-shortcuts-dialog";
import { ChatSidePanel } from "./chat-side-panel";
import { ChatThreadColumn, ChatThreadPanel } from "./chat-thread-panel";
import { ChatThreadSummary } from "./chat-thread-summary";
import { ChatThreadsButton, ChatThreadsPanel } from "./chat-threads-panel";

const NO_TYPING: readonly string[] = [];
const NO_CHANNELS: ChatChannelResponse[] = [];

const PANEL_TITLES = {
  threads: "thread.list.title",
  pins: "pins.title",
  members: "members.title",
  search: "search.title",
} as const satisfies Record<ChatSidePanelKind, string>;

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
        <ChatPaneHeader title={t("channel.title")} />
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

/**
 * Which channel the view shows: the one its path names (`/chats/<slug>`).
 * The URL is replaced, query kept, when it is not that channel's own path:
 * on `/chats` with an old `channelId` link, or after an admin renamed the
 * open channel (its slug follows the name). When the path names no channel,
 * or one the reader does not see, the URL is replaced with the first text
 * channel in the shared order, and what pointed into the other channel
 * (thread, jump target) is dropped; with no text channel at all it becomes
 * `/chats`. A channel that answers 404 `KAZ_NOT_015` was lost (the reader
 * left its space, or it moved to another space or was deleted): it is
 * skipped, the list is refetched, and a notice names it.
 */
function useOpenChannel(orgId: string) {
  const queryClient = useQueryClient();
  const router = useRouter();
  const pathname = usePathname();
  const searchParams = useSearchParams();
  const channelsQuery = useChatChannels();
  const { data: channels = NO_CHANNELS, isSuccess: ready } = channelsQuery;
  const [lostIds, setLostIds] = useState<ReadonlySet<string>>(() => new Set());
  const [lostName, setLostName] = useState<string | null>(null);
  // Channels the reader deletes here: their 404 is expected and names no loss.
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
  const readable = !!current && current.type === ChatChannelType.TEXT && !lostIds.has(current.id);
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
  const tPanels = useTranslations("chat");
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
  const isMobile = useIsMobile();
  const [replyTo, setReplyTo] = useState<ChatMessageResponse | null>(null);
  const [editing, setEditing] = useState<ChatMessageResponse | null>(null);
  // A thread being started on a message; it has no ID, so it is not in the URL.
  const [threadDraft, setThreadDraft] = useState<ChatMessageResponse | null>(null);
  // The thread was just created here: its composer takes the caret.
  const [focusThreadComposer, setFocusThreadComposer] = useState(false);
  // The thread was picked in a panel, which closes for it with the focus inside.
  const [threadTakesFocus, setThreadTakesFocus] = useState(false);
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
    (threadId: string, options?: { focus?: boolean; fromPanel?: boolean }) => {
      setThreadDraft(null);
      setThreadJump(null);
      setFocusThreadComposer(!!options?.focus);
      setThreadTakesFocus(!!options?.fromPanel);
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
      // The title field of the draft takes it.
      setThreadTakesFocus(false);
      if (thread) void setParams({ thread: null }, { history: "replace" });
    },
    [openThread, setParams, thread],
  );

  const jumpInChannel = useCallback(
    (messageId: string) => {
      if (!isMobile) {
        void setParams({ jump: messageId });
        return;
      }
      // On a phone the thread lies over the channel, so it goes to show the message.
      setThreadDraft(null);
      setThreadJump(null);
      void setParams({ jump: messageId, thread: null }, { history: "replace" });
    },
    [isMobile, setParams],
  );

  /** Shows a found or pinned message: a thread message in its thread's panel, any other in the channel. */
  const jumpToMessage = useCallback(
    (message: ChatMessageResponse, options?: { fromPanel: boolean }) => {
      if (message.threadId) {
        openThread(message.threadId, options);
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

  // ── The panel at the right ──

  const threadOpen = !!thread || !!threadDraft;
  const sidePanel = useChatSidePanel({
    threadOpen,
    onCloseThread: closeThread,
    searchText: q,
    // On a phone the panel holds the field itself, so it stays while the reader types another text.
    searchFieldInPanel: isMobile,
  });
  const { open: openPanel, close: closePanel, closeSearch, toggle: togglePanel } = sidePanel;
  const searchFieldRef = useRef<HTMLInputElement>(null);
  // The header has no room for the field on a phone; there it stands in the panel.
  const openSearch = useCallback(() => {
    if (isMobile) openPanel("search");
    else searchFieldRef.current?.focus();
    // An open thread stays: the results take its place once the reader types, clicks the field or presses Enter.
    if (q && !threadOpen) openPanel("search");
  }, [isMobile, openPanel, q, threadOpen]);
  const showTypedSearch = (hasText: boolean) => (hasText ? openPanel("search") : closeSearch());
  const goToSearchResults = (settled: boolean) => {
    // Shown at once, so there is a panel to move the focus to.
    if (sidePanel.panel !== "search") flushSync(() => openPanel("search"));
    focusChatSearchResults(settled);
  };
  // On a phone the panel lies over the messages, so it goes to show the one that was picked.
  const jumpFromPanel = (message: ChatMessageResponse) => {
    if (isMobile) closePanel();
    jumpToMessage(message, { fromPanel: true });
  };
  const openThreadFromPanel = (threadId: string) => {
    if (isMobile) closePanel();
    openThread(threadId, { fromPanel: true });
  };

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
        {message.thread && (
          <ChatThreadSummary
            thread={message.thread}
            users={message.users}
            active={message.thread.threadId === thread}
            onOpen={openThread}
          />
        )}
        {!message.deleted && <ChatReactions message={message} canReact={canWrite} />}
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
        className="bg-chat-main flex h-full flex-col outline-none focus-visible:ring-0 focus-visible:ring-offset-0"
      >
        <ChatPaneHeader glyph={channel && "#"} title={channel?.name ?? t("title")} topic={channel?.topic}>
          <div className="flex shrink-0 items-center gap-2.5 max-md:gap-0.5">
            {/* First in the row, so the panel buttons keep their place beside the search. */}
            <ChannelMenu
              channel={channel}
              onRemoving={onRemoving}
              onRemoveFailed={onRemoveFailed}
              onShortcuts={openShortcuts}
            />
            {channel && (
              <>
                <ChatThreadsButton active={sidePanel.panel === "threads"} onClick={() => togglePanel("threads")} />
                <ChatPanelButton
                  label={tPanels("pins.button")}
                  Icon={Pin}
                  active={sidePanel.panel === "pins"}
                  onClick={() => togglePanel("pins")}
                />
                <ChatPanelButton
                  label={tPanels("members.button")}
                  Icon={Users}
                  active={sidePanel.panel === "members"}
                  onClick={() => togglePanel("members")}
                />
                <ChatPanelButton
                  label={tPanels("search.button")}
                  Icon={Search}
                  active={sidePanel.panel === "search"}
                  onClick={() => togglePanel("search")}
                  className="min-[768px]:hidden"
                />
                {!isMobile && (
                  <ChatSearchField
                    inputRef={searchFieldRef}
                    onTyped={showTypedSearch}
                    onToResults={goToSearchResults}
                    showKeys
                    className="ml-1 h-7 w-[168px] max-[767px]:hidden"
                  />
                )}
              </>
            )}
          </div>
        </ChatPaneHeader>
        <ChatConnectionBanner />
        {lostName && (
          <div
            role="status"
            className="border-chat-border bg-chat-panel text-chat-foreground flex shrink-0 items-center gap-2 border-b px-[18px] py-1.5 text-xs max-md:px-3"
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
            <div className="bg-chat-glow flex min-w-0 flex-1 flex-col">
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
            <ChatThreadColumn open={!!thread || !!threadDraft} takeFocus={threadTakesFocus} onClose={closeThread}>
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
            {channel && sidePanel.panel && (
              <ChatSidePanel
                title={tPanels(PANEL_TITLES[sidePanel.panel])}
                narrow={sidePanel.panel === "members"}
                onClose={closePanel}
                // The results belong to the field; its button in the header shows on a phone only.
                returnFocusRef={sidePanel.panel === "search" && !isMobile ? searchFieldRef : undefined}
              >
                {sidePanel.panel === "threads" && (
                  <ChatThreadsPanel onOpen={openThreadFromPanel} />
                )}
                {sidePanel.panel === "pins" && <ChatPinsPanel onJump={jumpFromPanel} />}
                {sidePanel.panel === "members" && <ChatMembersPanel channelId={channel.id} />}
                {sidePanel.panel === "search" && <ChatSearchPanel field={isMobile} onJump={jumpFromPanel} />}
              </ChatSidePanel>
            )}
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
 * The channel header's settings: create, change and delete a channel for
 * OWNER and ADMIN, and the keyboard shortcuts for every reader.
 */
function ChannelMenu({
  channel,
  onRemoving,
  onRemoveFailed,
  onShortcuts,
}: {
  channel: ChatChannelResponse | undefined;
  /** Called as the reader deletes the channel, whose next read is then expected to be 404. */
  onRemoving: (channelId: string) => void;
  /** Called when that delete fails, so the channel's 404 is unexpected again. */
  onRemoveFailed: (channelId: string) => void;
  /** Opens the keyboard shortcuts (also Mod+/), which every reader can see, so the menu is always there. */
  onShortcuts: () => void;
}) {
  const t = useTranslations("chat.channels");
  const tShortcuts = useTranslations("chat.shortcuts");
  const router = useRouter();
  const canManage = useCanManageChatChannels();
  const [dialog, setDialog] = useState<"create" | "change" | null>(null);
  const [deleteOpen, setDeleteOpen] = useState(false);

  return (
    <>
      <DropdownMenu>
        <DropdownMenuTrigger asChild>
          <button type="button" className={chatToolButtonClass()} aria-label={t("menu")} title={t("menu")}>
            <Settings2 aria-hidden className="size-[17px]" strokeWidth={1.7} />
          </button>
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
          <DropdownMenuItem onClick={onShortcuts}>
            <Keyboard className="h-3.5 w-3.5" />
            {tShortcuts("button")}
          </DropdownMenuItem>
          {canManage && channel && <DropdownMenuSeparator />}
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
          <ChatChannelDeleteDialog
            channel={deleteOpen ? (channel ?? null) : null}
            onClose={() => setDeleteOpen(false)}
            onRemoving={onRemoving}
            onRemoveFailed={onRemoveFailed}
          />
        </>
      )}
    </>
  );
}
