"use client";

import { memo } from "react";
import { useFormatter, useNow, useTranslations } from "next-intl";
import { Archive, Lock, MessageCircle } from "lucide-react";
import { useDateFormat } from "@oba/shared/i18n/use-date-format";
import { cn } from "@oba/ui/lib/utils";
import { UserAvatar } from "@/components/ui/user-avatar";
import type { ChatThreadStatus, ChatThreadSummaryResponse, ChatUserResponse } from "../schemas";
import { chatPersonTone } from "../lib/chat-person-tone";

/** Relative times ("5 minutes ago") are refreshed this often. */
const RELATIVE_TIME_REFRESH_MS = 60_000;

/** The summary shows this many member avatars before "+N". */
const SUMMARY_AVATARS = 3;

/**
 * The time to show for a server timestamp in a relative time ("5 minutes
 * ago"): the server's clock may run a little ahead of the browser's, and an
 * event that already happened never shows as in the future.
 */
export function chatPastTime(at: string, now: Date): Date {
  return new Date(Math.min(new Date(at).getTime(), now.getTime()));
}

/** The small overlapping avatars of a thread's people, in their own colours, and "+N" for the rest. */
export function ChatThreadPeople({
  people,
  total,
  ringClassName = "ring-chat-side",
}: {
  people: readonly ChatUserResponse[];
  total: number;
  /** The colour of the surface they stand on, which cuts one avatar out of the next. */
  ringClassName?: string;
}) {
  const shown = people.slice(0, SUMMARY_AVATARS);
  const others = total - shown.length;
  return (
    <span className="flex shrink-0 items-center pl-1">
      {shown.map((user) => (
        <UserAvatar
          key={user.userId}
          user={{
            firstName: user.firstName ?? undefined,
            lastName: user.lastName ?? undefined,
            email: user.email ?? undefined,
          }}
          showName={false}
          avatarClassName={cn("-ml-1 size-4 ring-2", ringClassName)}
          fallbackClassName={cn("text-[6.5px] font-bold", chatPersonTone(user.userId).avatar)}
        />
      ))}
      {others > 0 && <span className="pl-1 font-mono text-[10px] text-chat-label">+{others}</span>}
    </span>
  );
}

/**
 * The reply count and the time of the last reply of a thread, as one line:
 * "3 replies · 5 minutes ago". A thread without replies shows only that.
 */
export function ChatThreadActivity({
  messageCount,
  lastMessageAt,
  className,
}: {
  messageCount: number;
  lastMessageAt: string;
  className?: string;
}) {
  const t = useTranslations("chat.thread.summary");
  const format = useFormatter();
  const now = useNow({ updateInterval: RELATIVE_TIME_REFRESH_MS });

  return (
    <span className={cn("text-muted-foreground inline-flex min-w-0 items-center gap-1.5 text-xs", className)}>
      <span className="shrink-0">{t("replies", { count: messageCount })}</span>
      {messageCount > 0 && (
        <>
          <span aria-hidden>·</span>
          <time dateTime={lastMessageAt} className="truncate" suppressHydrationWarning>
            {format.relativeTime(chatPastTime(lastMessageAt, now), now)}
          </time>
        </>
      )}
    </span>
  );
}

/**
 * The chip of a closed or archived thread; an active thread shows none, as
 * active is what a reader expects.
 */
export function ChatThreadStatusChip({ status, className }: { status: ChatThreadStatus; className?: string }) {
  const t = useTranslations("chat.thread.status");
  if (status === "ACTIVE") return null;
  const Icon = status === "CLOSED" ? Lock : Archive;
  return (
    <span
      className={cn(
        "inline-flex shrink-0 items-center gap-1 rounded-[2px] border border-chat-border px-1.5 py-px text-[11px] font-medium text-chat-muted",
        className,
      )}
    >
      <Icon className="h-3 w-3" aria-hidden />
      {status === "CLOSED" ? t("closed") : t("archived")}
    </span>
  );
}

interface ChatThreadSummaryProps {
  thread: ChatThreadSummaryResponse;
  /** The users of the root message's page; the preview members are among them. */
  users: Record<string, ChatUserResponse>;
  /** True while this thread is open in the panel. */
  active?: boolean;
  onOpen: (threadId: string) => void;
}

/**
 * The card under a message that started a thread, joined to the author's
 * avatar by a bent line: the title, up to three members with "+N", the reply
 * count, the time of the last reply and the chip of a closed or archived
 * thread. Clicking it opens the thread in the side panel.
 */
export const ChatThreadSummary = memo(function ChatThreadSummary({
  thread,
  users,
  active = false,
  onOpen,
}: ChatThreadSummaryProps) {
  const t = useTranslations("chat.thread");
  const { dayKey, formatDate, formatTime } = useDateFormat();
  const now = useNow({ updateInterval: RELATIVE_TIME_REFRESH_MS });
  const people = thread.memberPreviewIds.flatMap((userId) => users[userId] ?? []);
  const lastDay = dayKey(thread.lastMessageAt);
  const today = dayKey(now);
  // A day of an earlier year names its year, so it does not read as one of this year.
  const lastReply =
    lastDay === today
      ? formatTime(thread.lastMessageAt)
      : formatDate(thread.lastMessageAt, lastDay.slice(0, 4) === today.slice(0, 4) ? "monthDay" : "date");

  return (
    <div className="mt-0.5 -ml-7 flex max-w-[calc(100%+1.75rem)] items-start">
      <span
        aria-hidden
        className="mr-1.5 h-[18px] w-[22px] shrink-0 rounded-bl-[4px] border-b-[1.5px] border-l-[1.5px] border-chat-border"
      />
      <button
        type="button"
        onClick={() => onOpen(thread.threadId)}
        aria-label={t("summary.open", { title: thread.title })}
        aria-current={active ? "true" : undefined}
        className={cn(
          "focus-visible:ring-ring flex min-w-0 flex-wrap items-center gap-x-2.5 gap-y-1 rounded-[2px] border border-chat-border bg-chat-card px-2.5 py-[7px] text-left text-[12.5px] leading-tight text-chat-foreground transition-colors hover:border-chat-chip-border focus-visible:ring-2 focus-visible:outline-none",
          active && "border-chat-blue/70",
        )}
      >
        <MessageCircle className="size-3.5 shrink-0 stroke-[1.8] text-chat-link" aria-hidden />
        <span className="min-w-0 truncate font-semibold">{thread.title}</span>
        <ChatThreadPeople people={people} total={thread.memberCount} ringClassName="ring-chat-card" />
        <span className="shrink-0 font-mono text-[11px] text-chat-link">
          {t("summary.replies", { count: thread.messageCount })}
        </span>
        {thread.messageCount > 0 && (
          <time
            dateTime={thread.lastMessageAt}
            className="shrink-0 text-[11.5px] text-chat-label"
            suppressHydrationWarning
          >
            {t("summary.last", { time: lastReply })}
          </time>
        )}
        <ChatThreadStatusChip status={thread.status} />
      </button>
    </div>
  );
});
