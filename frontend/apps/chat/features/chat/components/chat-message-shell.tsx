"use client";

import {
  useEffect,
  useRef,
  useState,
  type CSSProperties,
  type ReactNode,
  type RefObject,
} from "react";
import { useTranslations } from "next-intl";
import { Pin, Reply } from "lucide-react";
import { cn } from "@oba/ui/lib/utils";
import { Tooltip, TooltipContent, TooltipProvider, TooltipTrigger } from "@oba/ui/sky/tooltip";
import type { UserAvatarUser } from "@/components/ui/user-avatar";
import { ChatUserAvatar } from "./chat-user-avatar";
import { ChatUserCard } from "./chat-user-card";
import type { UseDateFormat } from "@oba/shared/i18n/use-date-format";
import { chatPersonTone } from "../lib/chat-person-tone";
import { CHAT_SWIPE_OFFSET_VAR, CHAT_SWIPE_PROGRESS_VAR } from "../hooks/use-swipe-to-reply";
import {
  CHAT_MESSAGE_PART_ATTRIBUTE,
  CHAT_MESSAGE_ROW_ATTRIBUTE,
  ChatMessageMenus,
  ChatMessageToolbar,
  type ChatMessageRowController,
} from "./chat-message-actions";

/**
 * The attribute every row of a message list carries, with the row's ID: the
 * list finds rows by it to keep the reader's place and to scroll to a message.
 */
export const CHAT_ROW_ATTRIBUTE = "data-chat-row";

const partProps = { [CHAT_MESSAGE_PART_ATTRIBUTE]: "" };

// ── Row ─────────────────────────────────────────────────────────────

interface ChatRowFrameProps {
  rowId: string;
  /** A continuation of the previous message's author group: a dashed line instead of a header. */
  grouped: boolean;
  /** The message notifies the reader (a mention, or a reply to the reader's message): a blue wash that fades to the right. */
  mentioned?: boolean;
  /** Briefly marked after a jump to it. */
  highlighted?: boolean;
  /**
   * The message's actions (menus, swipe, row keys); a row without them
   * (deleted, unsent) is plain. The hover toolbar is not part of the frame:
   * the message places it on its own box with `HoverToolbar`.
   */
  interaction?: ChatMessageRowController | null;
  children: ReactNode;
}

const swipeContentStyle: CSSProperties = {
  transform: `translateX(var(${CHAT_SWIPE_OFFSET_VAR}, 0px))`,
};
const swipeArrowStyle: CSSProperties = { opacity: `var(${CHAT_SWIPE_PROGRESS_VAR}, 0)` };
const swipeArrowIconStyle: CSSProperties = {
  transform: `scale(calc(0.6 + 0.4 * var(${CHAT_SWIPE_PROGRESS_VAR}, 0)))`,
};

/**
 * One row of a message list, as wide as the list: its fill under the pointer,
 * its padding, the swipe and the menus. A continuation is parted from the
 * message above it by a dashed line that starts at the text.
 */
export function ChatRowFrame({
  rowId,
  grouped,
  mentioned,
  highlighted,
  interaction,
  children,
}: ChatRowFrameProps) {
  const swipe = !!interaction?.swipe;
  const frame = (
    <div
      {...{ [CHAT_ROW_ATTRIBUTE]: rowId }}
      {...(interaction ? { ...interaction.rowProps, [CHAT_MESSAGE_ROW_ATTRIBUTE]: "" } : {})}
      className={cn(
        "group/row relative px-[18px] transition-colors duration-500",
        grouped ? "py-[7px]" : "pt-2 pb-1.5",
        mentioned ? "bg-chat-mention" : "hover:bg-chat-hover",
        highlighted && "bg-chat-active",
        // Vertical scrolling stays the browser's; a horizontal move is the swipe.
        interaction &&
          "focus-visible:bg-chat-hover focus-visible:ring-ring touch-pan-y outline-none [-webkit-touch-callout:none] focus-visible:ring-2 focus-visible:ring-inset pointer-coarse:select-none",
        // While its toolbar shows, the row paints over its neighbours, which
        // the toolbar overlaps (the next one when it sits below the message).
        interaction && "focus-within:z-10 hover:z-10 has-[[data-state=open]]:z-10",
        // A swiped message leaves the row; it must not widen the list's scroll area while it does.
        swipe && "overflow-x-clip"
      )}
    >
      {grouped && (
        <span
          aria-hidden
          className="absolute top-0 right-[18px] left-[62px] border-t border-dashed border-chat-border"
        />
      )}
      {swipe && (
        <div
          aria-hidden
          style={swipeArrowStyle}
          className="pointer-events-none absolute inset-y-0 left-2 flex items-center transition-opacity duration-200 group-data-[swiping]/row:transition-none"
        >
          <span
            style={swipeArrowIconStyle}
            className="bg-primary/15 text-primary group-data-[swipe-armed]/row:bg-primary group-data-[swipe-armed]/row:text-primary-foreground flex size-7 items-center justify-center transition-[background-color,color,scale] duration-150 group-data-[swipe-armed]/row:scale-110 motion-reduce:transition-none"
          >
            <Reply className="size-4" />
          </span>
        </div>
      )}
      {swipe ? (
        <div
          style={swipeContentStyle}
          className="transition-transform duration-200 group-data-[swiping]/row:transition-none motion-reduce:transition-none"
        >
          {children}
        </div>
      ) : (
        children
      )}
    </div>
  );
  return interaction ? <ChatMessageMenus row={interaction}>{frame}</ChatMessageMenus> : frame;
}

// ── Toolbar ─────────────────────────────────────────────────────────

/** The nearest ancestor that scrolls vertically: the message list or the thread panel. */
function scrollParent(element: HTMLElement): HTMLElement | null {
  for (let node = element.parentElement; node; node = node.parentElement) {
    const { overflowY } = getComputedStyle(node);
    if (overflowY === "auto" || overflowY === "scroll") return node;
  }
  return null;
}

/**
 * Where the toolbar goes when its row is entered or takes focus: below the
 * message when there is too little space between it and the top of the scroll
 * area, as on the first visible message; otherwise above.
 */
function useToolbarSide(toolbarRef: RefObject<HTMLDivElement | null>): "top" | "bottom" {
  const [side, setSide] = useState<"top" | "bottom">("top");
  useEffect(() => {
    const toolbar = toolbarRef.current;
    const row = toolbar?.closest<HTMLElement>(`[${CHAT_MESSAGE_ROW_ATTRIBUTE}]`);
    if (!toolbar || !row) return;
    const place = () => {
      const box = toolbar.offsetParent;
      if (!box) return;
      const area = scrollParent(row);
      const areaTop = area ? area.getBoundingClientRect().top : 0;
      const room = box.getBoundingClientRect().top - areaTop;
      setSide(room < toolbar.offsetHeight ? "bottom" : "top");
    };
    row.addEventListener("pointerenter", place);
    row.addEventListener("focusin", place);
    return () => {
      row.removeEventListener("pointerenter", place);
      row.removeEventListener("focusin", place);
    };
  }, [toolbarRef]);
  return side;
}

/**
 * The hover toolbar of a message, at the right of the message's box, which is
 * `relative`: entirely above the box, its bottom edge on the box's top edge,
 * so it never covers the message it acts on (it overlaps the previous one
 * instead). Without room above it sits just below the box. Its 2px padding
 * towards the box keeps the pointer inside the row on the way to it.
 *
 * It shows while the row is hovered or holds keyboard focus, and stays while
 * its picker or menu is open, so they keep their anchor. It stays mounted and
 * fades in and out; hidden it is invisible, so it takes neither pointer nor
 * focus.
 */
export function HoverToolbar({ row }: { row: ChatMessageRowController }) {
  const ref = useRef<HTMLDivElement>(null);
  const placement = useToolbarSide(ref);
  return (
    <div
      ref={ref}
      data-side={placement}
      {...partProps}
      className={cn(
        "absolute right-0 bottom-full z-10 flex pb-0.5",
        "data-[side=bottom]:top-full data-[side=bottom]:bottom-auto data-[side=bottom]:pt-0.5 data-[side=bottom]:pb-0",
        "pointer-events-none invisible opacity-0 transition-[opacity,visibility] duration-100",
        "group-hover/row:pointer-events-auto group-hover/row:visible group-hover/row:opacity-100",
        "group-focus-within/row:pointer-events-auto group-focus-within/row:visible group-focus-within/row:opacity-100",
        "has-[[data-state=open]]:pointer-events-auto has-[[data-state=open]]:visible has-[[data-state=open]]:opacity-100"
      )}
    >
      <ChatMessageToolbar row={row} />
    </div>
  );
}

// ── Message ─────────────────────────────────────────────────────────

/** "(edited)" after the last word of a message, with the time of the edit in a tooltip. */
export function ChatEditedMark({ editedAt, dates }: { editedAt: string; dates: UseDateFormat }) {
  const t = useTranslations("chat.message");
  return (
    <TooltipProvider>
      <Tooltip>
        <TooltipTrigger asChild>
          <span className="ml-1.5 cursor-default text-[11px] whitespace-nowrap text-chat-label">{t("edited")}</span>
        </TooltipTrigger>
        <TooltipContent>
          <p suppressHydrationWarning>{t("editedAt", { time: dates.formatDateTime(editedAt) })}</p>
        </TooltipContent>
      </Tooltip>
    </TooltipProvider>
  );
}

/** Beside a message's time: that it is pinned. */
export function ChatPinnedMark() {
  const t = useTranslations("chat.message");
  return (
    <span className="inline-flex shrink-0 items-center" title={t("pinned")}>
      <Pin className="size-3" aria-hidden />
      <span className="sr-only">{t("pinned")}</span>
    </span>
  );
}

/**
 * Marks its content as a part of the message without adding a box: the body
 * column's gap still spaces the content's own elements, and an empty part
 * (no reactions, no files) takes no gap.
 */
export function ChatMessagePart({ children }: { children: ReactNode }) {
  return (
    <div {...partProps} className="contents">
      {children}
    </div>
  );
}

/** The time of a message, with its full date in the tooltip. */
function MessageTime({ createdAt, dates, className }: { createdAt: string; dates: UseDateFormat; className?: string }) {
  return (
    <time
      dateTime={createdAt}
      title={dates.formatDateTime(createdAt)}
      className={cn("font-mono whitespace-nowrap text-chat-label", className)}
      suppressHydrationWarning
    >
      {dates.formatTime(createdAt)}
    </time>
  );
}

interface ChatMessageLayoutProps {
  /** A continuation of the previous message's author group: only its time, at the right. */
  grouped: boolean;
  author: UserAvatarUser;
  /** The author's user ID: their avatar and name open their card. Null for nobody to open. */
  authorId?: string | null;
  name: string;
  createdAt: string;
  dates: UseDateFormat;
  /** The pin and the reader's own read receipt, beside the time. */
  marks?: ReactNode;
  /** The line of the message this one replies to. */
  quote?: ReactNode;
  /** Below the content: reactions, the thread summary, the send status. */
  footer?: ReactNode;
  /** The hover toolbar; the message's box anchors it. */
  toolbar?: ReactNode;
  /** The text and the files. */
  children: ReactNode;
}

/**
 * One message, the same for every author, the reader included: the avatar,
 * with whether its author is online, in a column of its own, and beside it the reply line, the name with the time,
 * the content and the footer. A continuation leaves the avatar column empty
 * and keeps its time at the right edge, where its content never reaches. It
 * has no row of its own, so a screen outside a message list can show a
 * message too.
 */
export function ChatMessageLayout({
  grouped,
  author,
  authorId,
  name,
  createdAt,
  dates,
  marks,
  quote,
  footer,
  toolbar,
  children,
}: ChatMessageLayoutProps) {
  return (
    <div className="relative flex gap-3">
      <div className="w-8 shrink-0">
        {!grouped && (
          <div {...partProps} className="mt-0.5 flex">
            <ChatUserCard userId={authorId} fallbackName={name} className="flex rounded-full hover:no-underline">
              <ChatUserAvatar userId={authorId} user={author} size="md" showName={false} fallbackClassName="text-[11px]" />
            </ChatUserCard>
          </div>
        )}
      </div>
      <div className={cn("flex min-w-0 flex-1 flex-col items-start gap-[3px]", grouped && (marks ? "pr-[74px]" : "pr-[46px]"))}>
        {quote && <ChatMessagePart>{quote}</ChatMessagePart>}
        {!grouped && (
          <div {...partProps} className="flex max-w-full items-baseline gap-2">
            <ChatUserCard userId={authorId} fallbackName={name} className="min-w-0">
              <span className={cn("block truncate text-[13.5px] font-semibold text-chat-foreground", authorId && chatPersonTone(authorId).name)}>{name}</span>
            </ChatUserCard>
            <MessageTime createdAt={createdAt} dates={dates} className="text-[10px]" />
            {marks && <span className="flex items-center gap-1 self-center">{marks}</span>}
          </div>
        )}
        {children}
        {footer && <ChatMessagePart>{footer}</ChatMessagePart>}
      </div>
      {grouped && (
        <span className="absolute top-px right-0 flex items-center gap-1 opacity-70 group-focus-within/row:opacity-100 group-hover/row:opacity-100">
          {marks}
          <MessageTime createdAt={createdAt} dates={dates} className="text-[9.5px]" />
        </span>
      )}
      {/* After the footer, so the Tab order follows the reading order. */}
      {toolbar}
    </div>
  );
}

/** The text of a message, only as wide as its longest line, so the space beside it still belongs to the row. */
export function ChatMessageText({ children }: { children: ReactNode }) {
  return (
    <div {...partProps} className="max-w-full min-w-0">
      {children}
    </div>
  );
}
