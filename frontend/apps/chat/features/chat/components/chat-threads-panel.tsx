"use client";

import { useState } from "react";
import { useTranslations } from "next-intl";
import { AlertCircle, Archive, Loader2, Lock, MessageCircleMore, type LucideIcon } from "lucide-react";
import { cn } from "@oba/ui/lib/utils";
import { Button } from "@oba/ui/sky/button";
import { Tabs, TabsContent, TabsList, TabsTrigger } from "@oba/ui/sky/tabs";
import { useChatOpenChannelId } from "../hooks/use-chat-channels";
import { useChatThreads } from "../hooks/use-chat-messages";
import {
  chatConversationMentions,
  chatConversationUnread,
  chatThreadNotifications,
  useChatUnread,
} from "../hooks/use-mark-read";
import type { ChatThreadStatus } from "../schemas";
import { ChatPanelButton } from "./chat-pane-header";
import { ChatThreadActivity, ChatThreadPeople } from "./chat-thread-summary";

/** The tabs of the list, one per effective status, in the order shown. */
const THREAD_TABS: readonly {
  status: ChatThreadStatus;
  label: "active" | "closed" | "archived";
  empty: "emptyActive" | "emptyClosed" | "emptyArchived";
  Icon: LucideIcon;
}[] = [
  { status: "ACTIVE", label: "active", empty: "emptyActive", Icon: MessageCircleMore },
  { status: "CLOSED", label: "closed", empty: "emptyClosed", Icon: Lock },
  { status: "ARCHIVED", label: "archived", empty: "emptyArchived", Icon: Archive },
];

function isThreadStatus(value: string): value is ChatThreadStatus {
  return THREAD_TABS.some((tab) => tab.status === value);
}

/** Notification counts above this show as "99+". */
const COUNT_MAX = 99;

/** A notification count as shown in a badge: "99+" above 99. */
function shownCount(count: number): string {
  return count > COUNT_MAX ? `${COUNT_MAX}+` : String(count);
}

/** Reads out a notification count, saying "more than 99" above 99 as the badge does. */
function useNotificationsLabel(): (count: number) => string {
  const t = useTranslations("chat.thread.list");
  return (count) =>
    count > COUNT_MAX ? t("notificationsCapped", { count: COUNT_MAX }) : t("notifications", { count });
}

/** The red notification badge; red always means a notification. */
const NOTIFICATION_BADGE_CLASS =
  "bg-chat-alert grid h-4 min-w-4 shrink-0 place-items-center rounded-full px-1 text-[10px] leading-none font-semibold text-white tabular-nums";

/** The neutral mark of unread messages without a notification. */
const UNREAD_DOT_CLASS = "bg-chat-strong size-2 shrink-0 rounded-full";

/**
 * The header button of the threads panel, with the unread state of the
 * channel's threads: a red count of notifications, or a dot for unread
 * messages without one.
 */
export function ChatThreadsButton({ active, onClick }: { active: boolean; onClick: () => void }) {
  const t = useTranslations("chat.thread.list");
  const { data: unread } = useChatUnread();
  const notificationsLabel = useNotificationsLabel();
  const channelId = useChatOpenChannelId();
  const { mentionCount, hasUnread } = chatThreadNotifications(unread, channelId);
  const stateLabel = mentionCount > 0 ? notificationsLabel(mentionCount) : hasUnread ? t("hasUnread") : null;

  return (
    <ChatPanelButton
      label={stateLabel ? `${t("button")}, ${stateLabel}` : t("button")}
      Icon={MessageCircleMore}
      active={active}
      onClick={onClick}
    >
      {mentionCount > 0 ? (
        <span aria-hidden className={cn(NOTIFICATION_BADGE_CLASS, "absolute -top-0.5 -right-1")}>
          {shownCount(mentionCount)}
        </span>
      ) : (
        hasUnread && <span aria-hidden className={cn(UNREAD_DOT_CLASS, "absolute top-1 right-1")} />
      )}
    </ChatPanelButton>
  );
}

interface ChatThreadsPanelProps {
  /** The thread open in the panel, marked in the list. */
  activeThreadId: string | null;
  onOpen: (threadId: string) => void;
}

/**
 * The active, the closed and the archived threads of the channel, most
 * recent activity first, paged by keyset. A list is fetched only while its
 * tab is shown.
 */
export function ChatThreadsPanel({ activeThreadId, onOpen }: ChatThreadsPanelProps) {
  const t = useTranslations("chat.thread.list");
  const [tab, setTab] = useState<ChatThreadStatus>("ACTIVE");

  return (
    <Tabs value={tab} onValueChange={(value) => isThreadStatus(value) && setTab(value)}>
      <TabsList className="border-chat-border bg-chat-field w-full gap-0 rounded-[2px] border p-0.5">
        {THREAD_TABS.map(({ status, label }) => (
          <TabsTrigger key={status} value={status} className="data-[state=active]:bg-chat-active data-[state=active]:text-chat-link flex-1 justify-center rounded-[2px] text-xs data-[state=active]:shadow-none">
            {t(label)}
          </TabsTrigger>
        ))}
      </TabsList>
      {THREAD_TABS.map(({ status, empty, Icon }) => (
        <TabsContent key={status} value={status}>
          <ThreadPage
            status={status}
            emptyLabel={t(empty)}
            EmptyIcon={Icon}
            enabled={tab === status}
            activeThreadId={activeThreadId}
            onOpen={onOpen}
          />
        </TabsContent>
      ))}
    </Tabs>
  );
}

interface ThreadPageProps {
  status: ChatThreadStatus;
  emptyLabel: string;
  EmptyIcon: LucideIcon;
  enabled: boolean;
  activeThreadId: string | null;
  onOpen: (threadId: string) => void;
}

function ThreadPage({ status, emptyLabel, EmptyIcon, enabled, activeThreadId, onOpen }: ThreadPageProps) {
  const t = useTranslations("chat.thread.list");
  const notificationsLabel = useNotificationsLabel();
  const { data: unread } = useChatUnread();
  const channelId = useChatOpenChannelId();
  const {
    data,
    error,
    isPending,
    isError,
    isFetching,
    refetch,
    fetchNextPage,
    hasNextPage,
    isFetchingNextPage,
    isFetchNextPageError,
  } = useChatThreads(channelId, status, { enabled });
  // Only active threads count as unread; closed and archived ones never show a mark.
  const counted = status === "ACTIVE";
  const threads = data?.pages.flatMap((page) => page.items) ?? [];

  if (isPending) {
    return (
      <div className="text-muted-foreground flex items-center justify-center gap-2 py-8 text-xs">
        <Loader2 className="h-4 w-4 animate-spin" />
        {t("loading")}
      </div>
    );
  }

  if (isError && !data) {
    return (
      <div role="alert" className="flex flex-col items-center gap-2 py-6 text-center">
        <AlertCircle className="text-destructive h-5 w-5" />
        <p className="text-foreground text-xs font-medium">{t("loadError")}</p>
        {error?.message && <p className="text-muted-foreground text-xs">{error.message}</p>}
        <Button variant="outline" size="sm" className="h-7" disabled={isFetching} onClick={() => void refetch()}>
          {t("retry")}
        </Button>
      </div>
    );
  }

  if (threads.length === 0) {
    return (
      <div className="text-muted-foreground flex flex-col items-center gap-2 py-8 text-center text-xs">
        <EmptyIcon className="h-5 w-5" />
        {emptyLabel}
      </div>
    );
  }

  return (
    <div className="flex flex-col gap-1">
      <ul className="flex flex-col gap-0.5">
        {threads.map((thread) => {
          const unreadCount = counted ? chatConversationUnread(unread, thread.channelId, thread.id) : 0;
          const mentionCount = counted ? chatConversationMentions(unread, thread.channelId, thread.id) : 0;
          return (
            <li key={thread.id}>
              <button
                type="button"
                onClick={() => onOpen(thread.id)}
                aria-current={thread.id === activeThreadId ? "true" : undefined}
                className={cn(
                  "hover:bg-chat-hover flex w-full cursor-pointer items-center gap-2.5 rounded-[2px] px-1.5 py-2 text-left transition-colors",
                  "focus-visible:ring-chat-blue focus-visible:ring-2 focus-visible:outline-none",
                  thread.id === activeThreadId && "bg-chat-active",
                )}
              >
                <div className="flex min-w-0 flex-1 flex-col gap-0.5">
                  <span className="flex min-w-0 items-center gap-1.5">
                    <span
                      className={cn(
                        "truncate text-[13px]",
                        unreadCount > 0 ? "text-chat-strong font-semibold" : "text-chat-text font-medium",
                      )}
                    >
                      {thread.title}
                    </span>
                    {mentionCount > 0 ? (
                      <span aria-hidden className={NOTIFICATION_BADGE_CLASS}>
                        @{shownCount(mentionCount)}
                      </span>
                    ) : (
                      unreadCount > 0 && <span aria-hidden className={UNREAD_DOT_CLASS} />
                    )}
                    {unreadCount > 0 && (
                      <span className="sr-only">
                        , {t("unread", { count: unreadCount })}
                        {mentionCount > 0 && `, ${notificationsLabel(mentionCount)}`}
                      </span>
                    )}
                  </span>
                  <ChatThreadActivity messageCount={thread.messageCount} lastMessageAt={thread.lastMessageAt} className="text-chat-label" />
                </div>
                <ChatThreadPeople
                  people={thread.members}
                  total={thread.rootMessage.thread?.memberCount ?? thread.members.length}
                />
              </button>
            </li>
          );
        })}
      </ul>
      {isFetchNextPageError ? (
        <div role="alert" className="flex items-center justify-center gap-2 py-1 text-xs">
          <AlertCircle className="text-destructive h-4 w-4 shrink-0" />
          <span className="text-foreground">{t("loadMoreError")}</span>
          <Button variant="outline" size="sm" className="h-7" onClick={() => void fetchNextPage()}>
            {t("retry")}
          </Button>
        </div>
      ) : (
        hasNextPage && (
          <Button
            variant="ghost"
            size="sm"
            className="h-7 self-center text-xs"
            disabled={isFetchingNextPage}
            onClick={() => void fetchNextPage()}
          >
            {isFetchingNextPage && <Loader2 className="h-3.5 w-3.5 animate-spin" />}
            {t("loadMore")}
          </Button>
        )
      )}
    </div>
  );
}
