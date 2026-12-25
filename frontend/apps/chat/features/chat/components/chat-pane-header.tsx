"use client";

import type { ReactNode } from "react";
import type { LucideIcon } from "lucide-react";
import { cn } from "@oba/ui/lib/utils";

/** Marks the header buttons that show a panel, so an open panel finds the button that opened it. */
export const CHAT_PANEL_BUTTON_ATTRIBUTE = "data-chat-panel-button";

interface ChatPaneHeaderProps {
  /** The sign before the name: # for a channel, @ for a person. */
  glyph?: ReactNode;
  title: string;
  /** What the channel is for, or who is in the conversation. */
  topic?: string | null;
  /** The controls at the right. */
  children?: ReactNode;
}

/** The bar above the messages of a channel or a direct conversation. */
export function ChatPaneHeader({ glyph, title, topic, children }: ChatPaneHeaderProps) {
  return (
    <header className="text-chat-foreground relative flex h-[52px] shrink-0 items-center gap-2.5 pr-3 pl-[18px] max-md:gap-1.5 max-md:pl-3">
      {glyph && (
        <span aria-hidden className="text-chat-link shrink-0 font-mono text-[15px]">
          {glyph}
        </span>
      )}
      {/* One row beside the controls; on a phone the topic stands below the name, where it has room. */}
      <div className="flex min-w-0 flex-1 flex-col justify-center md:contents">
        <h1 className={cn("min-w-0 truncate text-[14.5px] font-semibold max-md:leading-5", topic ? "md:shrink-0" : "md:flex-1")}>
          {title}
        </h1>
        {topic && (
          <>
            <span aria-hidden className="bg-chat-border h-4 w-px shrink-0 max-md:hidden" />
            <p
              className="text-chat-muted min-w-0 truncate text-[12.5px] max-md:text-[11px] max-md:leading-4 md:flex-1"
              title={topic}
            >
              {topic}
            </p>
          </>
        )}
      </div>
      {children}
      <span aria-hidden className="bg-chat-hairline absolute inset-x-0 bottom-0 h-px" />
    </header>
  );
}

/** The look of an icon button in the header; `active` marks the panel it opened. */
export function chatToolButtonClass(active = false): string {
  return cn(
    "focus-visible:ring-chat-blue relative grid size-[30px] shrink-0 cursor-pointer place-items-center rounded-[2px] outline-none transition-colors focus-visible:ring-2",
    active
      ? "bg-chat-active text-chat-link after:bg-chat-blue after:absolute after:inset-x-[7px] after:-bottom-[11px] after:h-0.5 after:shadow-[0_0_8px_rgb(74_163_255/0.7)] after:content-['']"
      : "text-chat-muted hover:bg-chat-hover hover:text-chat-foreground",
  );
}

/** An icon button of the header that shows or hides a panel at the right. */
export function ChatPanelButton({
  label,
  Icon,
  active,
  onClick,
  className,
  children,
}: {
  label: string;
  Icon: LucideIcon;
  active: boolean;
  onClick: () => void;
  className?: string;
  /** A mark on the icon, such as an unread count. */
  children?: ReactNode;
}) {
  return (
    <button
      {...{ [CHAT_PANEL_BUTTON_ATTRIBUTE]: "" }}
      type="button"
      aria-label={label}
      aria-pressed={active}
      title={label}
      onClick={onClick}
      className={cn(chatToolButtonClass(active), className)}
    >
      <Icon aria-hidden className="size-[17px]" strokeWidth={1.7} />
      {children}
    </button>
  );
}
