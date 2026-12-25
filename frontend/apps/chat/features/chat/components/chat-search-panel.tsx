"use client";

import { type ReactNode, type Ref, useEffect, useRef, useState } from "react";
import { useTranslations } from "next-intl";
import {
  AlertCircle,
  CornerDownRight,
  Loader2,
  MessageCircleMore,
  Search,
  SearchX,
} from "lucide-react";
import { useDebounce } from "@oba/shared/hooks/use-debounce";
import { cn } from "@oba/ui/lib/utils";
import { Button } from "@oba/ui/sky/button";
import {
  Select,
  SelectContent,
  SelectItem,
  SelectTrigger,
  SelectValue,
} from "@/components/ui/select";
import { getDisplayName } from "@/components/ui/user-avatar";
import { useDateFormat } from "@oba/shared/i18n/use-date-format";
import { useChatOpenChannelId } from "../hooks/use-chat-channels";
import { useChatMembers, useChatSearch, useChatThread } from "../hooks/use-chat-messages";
import { useChatParams } from "../hooks/use-chat-params";
import { useChatTextLabels } from "../hooks/use-chat-text-labels";
import { useIsApplePlatform } from "../hooks/use-is-apple-platform";
import { chatMessagePlainText } from "../lib/chat-message-text";
import { chatPersonTone } from "../lib/chat-person-tone";
import { CHAT_CHANNEL_SHORTCUTS, chatBindingParts } from "../lib/chat-shortcuts";
import { CHAT_SEARCH_MIN, type ChatMessageResponse } from "../schemas";
import { CHAT_SIDE_PANEL_ATTRIBUTE } from "./chat-side-panel";
import { ChatUserAvatar } from "./chat-user-avatar";

/** The author filter's value for "every author"; a Select item cannot have an empty value. */
const ANY_AUTHOR = "any";

/** Characters of context kept before a match, so the match is visible in a clamped snippet. */
const SNIPPET_LEAD = 40;

/**
 * The text with the first case-insensitive occurrence of `query` marked. The
 * server matches the same way, on the stored text; a match that lies inside a
 * token (an ID) is not visible as text, so the snippet is shown unmarked then.
 */
function highlight(text: string, query: string | undefined): ReactNode {
  const needle = query?.trim().toLowerCase();
  const index = needle ? text.toLowerCase().indexOf(needle) : -1;
  if (!needle || index < 0) return text;
  const start = Math.max(0, index - SNIPPET_LEAD);
  return (
    <>
      {start > 0 && "…"}
      {text.slice(start, index)}
      <mark className="bg-chat-mention-chip text-chat-link rounded-[2px] font-semibold">
        {text.slice(index, index + needle.length)}
      </mark>
      {text.slice(index + needle.length)}
    </>
  );
}

/** "in thread {title}" for a message inside a thread; the title comes from the cached thread. */
function ThreadName({ threadId }: { threadId: string }) {
  const t = useTranslations("chat.found");
  const { data: thread } = useChatThread(threadId);
  // Until the thread is in (or when it cannot be read) the row still says it is in a thread.
  return (
    <span className="inline-flex min-w-0 items-center gap-1">
      <MessageCircleMore className="h-3 w-3 shrink-0" aria-hidden />
      <span className="truncate">
        {thread ? t("inThread", { title: thread.title }) : t("inAThread")}
      </span>
    </span>
  );
}

interface ChatFoundMessageProps {
  message: ChatMessageResponse;
  /** Marked in the snippet. */
  query?: string;
  onJump: (message: ChatMessageResponse) => void;
}

/**
 * A message found by the search or listed among the pins: author, time, the
 * thread it is in, a snippet and Jump.
 */
export function ChatFoundMessage({ message, query, onJump }: ChatFoundMessageProps) {
  const t = useTranslations("chat.found");
  const labels = useChatTextLabels();
  const dates = useDateFormat();
  const author = message.author;
  const authorUser = author
    ? {
        firstName: author.firstName ?? undefined,
        lastName: author.lastName ?? undefined,
        email: author.email,
      }
    : {};
  const name = author ? getDisplayName(authorUser) : labels.unknownMember;
  const text = chatMessagePlainText(message, labels);

  return (
    <div className="hover:bg-chat-hover flex gap-2.5 rounded-[2px] px-1.5 py-2">
      <ChatUserAvatar userId={author?.userId} user={authorUser} size="sm" showName={false} className="self-start" />
      <div className="flex min-w-0 flex-1 flex-col gap-0.5">
        <div className="flex min-w-0 items-baseline gap-2">
          <span className={cn("truncate text-[13px] font-semibold", author && chatPersonTone(author.userId).name)}>
            {name}
          </span>
          <time dateTime={message.createdAt} className="text-chat-label shrink-0 font-mono text-[10px]">
            {dates.formatDateTime(message.createdAt)}
          </time>
        </div>
        {message.threadId && (
          <div className="text-chat-muted flex min-w-0 text-[11.5px]">
            <ThreadName threadId={message.threadId} />
          </div>
        )}
        <p className="text-chat-text line-clamp-3 text-[13px] break-words">
          {text ? (
            highlight(text, query)
          ) : (
            <span className="text-muted-foreground italic">{t("noText")}</span>
          )}
        </p>
      </div>
      <Button
        variant="outline"
        size="sm"
        className="border-chat-border h-6 shrink-0 gap-1 self-start rounded-[2px] px-1.5 text-[11px]"
        onClick={() => onJump(message)}
        aria-label={t("jumpTo", { name })}
      >
        <CornerDownRight className="h-3.5 w-3.5" />
        {t("jump")}
      </Button>
    </div>
  );
}

/** Typing rests this long before the text is searched. */
const SEARCH_DELAY_MS = 400;

/** The keys that reach the search, shown inside its field. */
const SEARCH_BINDING = CHAT_CHANNEL_SHORTCUTS.find((shortcut) => shortcut.id === "search")?.bindings[0];

/**
 * Moves the focus from the search field to the first result. Until the results
 * of the text are in, the panel holds it, and the list takes it from there.
 */
export function focusChatSearchResults(settled: boolean): void {
  const panel = document.querySelector<HTMLElement>(`[${CHAT_SIDE_PANEL_ATTRIBUTE}]`);
  const first = settled ? panel?.querySelector<HTMLElement>("li button") : null;
  (first ?? panel)?.focus();
}

/**
 * The search field. The text lives in the URL (`q`), so a search survives a
 * reload; it follows the typing after a short rest, and the field follows it
 * back when the URL changes by itself (Back, another channel).
 */
export function ChatSearchField({
  inputRef,
  onTyped,
  onToResults,
  className,
  showKeys = false,
}: {
  inputRef?: Ref<HTMLInputElement>;
  /** Called as the reader types, and on a click in the field: true while it holds text. */
  onTyped?: (hasText: boolean) => void;
  /** Called on Enter and ArrowDown; `settled` is false when the results for the text are still to come. */
  onToResults?: (settled: boolean) => void;
  className?: string;
  /** Shows the shortcut that puts the caret here. */
  showKeys?: boolean;
}) {
  const t = useTranslations("chat.search");
  const isApple = useIsApplePlatform();
  const [{ q }, setParams] = useChatParams();
  const [text, setText] = useState(q ?? "");
  const [followed, setFollowed] = useState(q);
  if (followed !== q) {
    setFollowed(q);
    if ((q ?? "") !== text.trim()) setText(q ?? "");
  }
  const { debouncedValue } = useDebounce(text, SEARCH_DELAY_MS);
  useEffect(() => {
    void setParams({ q: debouncedValue.trim() || null });
  }, [debouncedValue, setParams]);

  const change = (value: string) => {
    setText(value);
    onTyped?.(value !== "");
  };

  return (
    <label
      className={cn(
        "border-chat-border bg-chat-field text-chat-label cursor-text focus-within:border-chat-blue flex h-7 items-center gap-1.5 rounded-[2px] border px-2",
        className,
      )}
    >
      <Search aria-hidden className="size-[13px] shrink-0" strokeWidth={2} />
      <input
        ref={inputRef}
        type="search"
        value={text}
        placeholder={t("button")}
        aria-label={t("title")}
        aria-keyshortcuts={showKeys ? "Control+F Meta+F" : undefined}
        onChange={(event) => change(event.target.value)}
        // Brings back results that were closed while their text stayed here.
        onClick={() => text && onTyped?.(true)}
        onKeyDown={(event) => {
          if (!text || event.nativeEvent.isComposing) return;
          if (event.key === "Escape") {
            event.preventDefault();
            change("");
          } else if (event.key === "Enter" || event.key === "ArrowDown") {
            event.preventDefault();
            const next = text.trim() || null;
            if (next !== q) void setParams({ q: next });
            onToResults?.(next === q);
          }
        }}
        className="text-chat-foreground placeholder:text-chat-label min-w-0 flex-1 bg-transparent text-[12.5px] outline-none focus-visible:ring-0 focus-visible:ring-offset-0 max-md:text-base"
      />
      {showKeys && !text && SEARCH_BINDING && (
        <kbd aria-hidden className="border-chat-border shrink-0 rounded-[2px] border px-1 font-mono text-[9.5px]">
          {chatBindingParts(SEARCH_BINDING, isApple)
            .map((part) => ("text" in part ? part.text : part.word))
            .join(isApple ? "" : " ")}
        </kbd>
      )}
    </label>
  );
}

/**
 * The search's results: messages of the channel and its threads that contain
 * the text, newest first, 25 at a time, optionally of one author. It runs
 * from 2 characters. `field` puts the search field on top, for a phone whose
 * header has no room for it.
 */
export function ChatSearchPanel({
  field,
  onJump,
}: {
  field: boolean;
  /** Shows the message: in the channel around it, or in its thread's panel. */
  onJump: (message: ChatMessageResponse) => void;
}) {
  const [{ q, author }, setParams] = useChatParams();
  return (
    <div className="flex flex-col gap-2 px-1.5">
      {field && <ChatSearchField className="h-9" onToResults={focusChatSearchResults} />}
      <AuthorFilter value={author} onChange={(authorId) => void setParams({ author: authorId })} />
      <SearchResults q={q} author={author} onJump={onJump} />
    </div>
  );
}

function AuthorFilter({
  value,
  onChange,
}: {
  value: string | null;
  onChange: (authorId: string | null) => void;
}) {
  const t = useTranslations("chat.search");
  const { data: members, isError } = useChatMembers();

  return (
    <Select
      value={value ?? ANY_AUTHOR}
      onValueChange={(next) => onChange(next === ANY_AUTHOR ? null : next)}
    >
      <SelectTrigger size="sm" className="border-chat-border bg-chat-field dark:bg-chat-field h-8 w-full rounded-[2px]" aria-label={t("author")}>
        <SelectValue placeholder={t("anyAuthor")} />
      </SelectTrigger>
      <SelectContent>
        <SelectItem value={ANY_AUTHOR}>{t("anyAuthor")}</SelectItem>
        {/* A filter from the URL stays selectable while the members load or when they failed. */}
        {value && !members?.some((member) => member.userId === value) && (
          <SelectItem value={value}>
            {isError ? t("authorsLoadError") : t("selectedAuthor")}
          </SelectItem>
        )}
        {members?.map((member) => (
          <SelectItem key={member.userId} value={member.userId}>
            {getDisplayName({
              firstName: member.firstName ?? undefined,
              lastName: member.lastName ?? undefined,
              email: member.email ?? undefined,
            })}
          </SelectItem>
        ))}
      </SelectContent>
    </Select>
  );
}

function SearchResults({
  q,
  author,
  onJump,
}: {
  q: string | null;
  author: string | null;
  onJump: (message: ChatMessageResponse) => void;
}) {
  const t = useTranslations("chat.search");
  const text = (q ?? "").trim();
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
  } = useChatSearch(text, author, channelId);

  const messages = data?.pages.flatMap((page) => page.items) ?? [];
  const tooShort = text.length < CHAT_SEARCH_MIN;

  return (
    <>
      {/* Always in the page, so a screen reader hears each change of the state. */}
      <div role="status" className="text-chat-muted text-center text-xs">
        {tooShort ? (
          <p className="py-6">{t("hint", { min: CHAT_SEARCH_MIN })}</p>
        ) : isPending ? (
          <p className="flex items-center justify-center gap-2 py-8">
            <Loader2 className="h-4 w-4 animate-spin" aria-hidden />
            {t("loading")}
          </p>
        ) : !data ? null : messages.length === 0 ? (
          <p className="flex flex-col items-center gap-2 py-8">
            <SearchX className="h-5 w-5" aria-hidden />
            {t("empty")}
          </p>
        ) : (
          <span className="sr-only">{t("resultCount", { count: messages.length })}</span>
        )}
      </div>
      {!tooShort && isError && !data && (
        <div role="alert" className="flex flex-col items-center gap-2 py-6 text-center">
          <AlertCircle className="text-destructive h-5 w-5" />
          <p className="text-foreground text-xs font-medium">{t("loadError")}</p>
          {error?.message && <p className="text-muted-foreground text-xs">{error.message}</p>}
          <Button variant="outline" size="sm" className="h-7" disabled={isFetching} onClick={() => void refetch()}>
            {t("retry")}
          </Button>
        </div>
      )}
      {!tooShort && messages.length > 0 && (
        <div className="-mx-1.5 flex flex-col gap-1">
          <ResultList text={text} messages={messages} onJump={onJump} />
          <ChatLoadMore
            hasNextPage={hasNextPage}
            isFetchingNextPage={isFetchingNextPage}
            isFetchNextPageError={isFetchNextPageError}
            fetchNextPage={fetchNextPage}
            labels={{ loadMore: t("loadMore"), loadMoreError: t("loadMoreError"), retry: t("retry") }}
          />
        </div>
      )}
    </>
  );
}

function ResultList({
  text,
  messages,
  onJump,
}: {
  text: string;
  messages: ChatMessageResponse[];
  onJump: (message: ChatMessageResponse) => void;
}) {
  const t = useTranslations("chat.search");
  const listRef = useRef<HTMLUListElement>(null);
  // The reader went on to the results before they were in: the panel kept the focus for them.
  useEffect(() => {
    const panel = listRef.current?.closest(`[${CHAT_SIDE_PANEL_ATTRIBUTE}]`);
    if (panel && panel === document.activeElement) focusChatSearchResults(true);
  }, [text]);

  return (
    <ul ref={listRef} className="flex flex-col" aria-label={t("results")}>
      {messages.map((message) => (
        <li key={message.id}>
          <ChatFoundMessage message={message} query={text} onJump={onJump} />
        </li>
      ))}
    </ul>
  );
}

interface LoadMoreProps {
  hasNextPage: boolean;
  isFetchingNextPage: boolean;
  isFetchNextPageError: boolean;
  fetchNextPage: () => Promise<unknown>;
  labels: { loadMore: string; loadMoreError: string; retry: string };
}

/** "Load more" below a newest-first list, or the error of the last attempt with Retry. */
export function ChatLoadMore({
  hasNextPage,
  isFetchingNextPage,
  isFetchNextPageError,
  fetchNextPage,
  labels,
}: LoadMoreProps) {
  if (isFetchNextPageError) {
    return (
      <div role="alert" className="flex items-center justify-center gap-2 py-1 text-xs">
        <AlertCircle className="text-destructive h-4 w-4 shrink-0" />
        <span className="text-foreground">{labels.loadMoreError}</span>
        <Button variant="outline" size="sm" className="h-7" onClick={() => void fetchNextPage()}>
          {labels.retry}
        </Button>
      </div>
    );
  }
  if (!hasNextPage) return null;
  return (
    <Button
      variant="ghost"
      size="sm"
      className="h-7 self-center text-xs"
      disabled={isFetchingNextPage}
      onClick={() => void fetchNextPage()}
    >
      {isFetchingNextPage && <Loader2 className="h-3.5 w-3.5 animate-spin" />}
      {labels.loadMore}
    </Button>
  );
}
