"use client";

import { type KeyboardEvent, type ReactNode, type RefObject, useEffect, useRef } from "react";
import { useTranslations } from "next-intl";
import { X } from "lucide-react";
import { cn } from "@oba/ui/lib/utils";
import { Sheet, SheetContent, SheetTitle } from "@oba/ui/components/sheet";
import { useIsMobile } from "@oba/ui/hooks/use-mobile";
import { CHAT_PANEL_BUTTON_ATTRIBUTE, chatToolButtonClass } from "./chat-pane-header";

/** The surface of everything that stands at the right of the messages. */
export const CHAT_SIDE_SURFACE = "bg-chat-side text-chat-foreground [--chat-surface:var(--chat-side)]";

/** A heading inside a panel: a small square, the text, and a line to the edge. */
export function ChatPanelHeading({
  as: Heading = "h3",
  children,
  marked = false,
}: {
  as?: "h2" | "h3";
  children: ReactNode;
  /** Draws the square in green, for people who are online. */
  marked?: boolean;
}) {
  return (
    <div className="flex min-w-0 flex-1 items-center gap-2 px-1.5">
      <span aria-hidden className={cn("size-[7px] shrink-0 border", marked ? "border-chat-online" : "border-chat-label")} />
      <Heading className="text-chat-label truncate font-mono text-[9.5px] font-normal tracking-[0.16em] uppercase">
        {children}
      </Heading>
      <span aria-hidden className="bg-chat-border h-px min-w-2 flex-1" />
    </div>
  );
}

/** Marks the open panel, so the search field can move the focus into it. */
export const CHAT_SIDE_PANEL_ATTRIBUTE = "data-chat-side-panel";

/** The header button of the panel that is open; one panel is open at a time. */
const OPEN_PANEL_BUTTON = `[${CHAT_PANEL_BUTTON_ATTRIBUTE}][aria-pressed="true"]`;

interface ChatSidePanelProps {
  title: string;
  onClose: () => void;
  /** The members: narrow, and without a title bar, because their groups are the headings. */
  narrow?: boolean;
  /** Takes the focus when the panel closes, for a panel that no visible header button opened. */
  returnFocusRef?: RefObject<HTMLElement | null>;
  children: ReactNode;
}

/**
 * The place at the right of the messages: a column on a wide screen, a sheet
 * over the messages on a phone. Opened with its header button it takes the
 * focus, because it stands after every message in the Tab order; a panel that
 * shows by itself, or while the reader types a search, leaves the focus where
 * it is. Escape inside it closes it and gives the focus back.
 */
export function ChatSidePanel({ title, onClose, narrow = false, returnFocusRef, children }: ChatSidePanelProps) {
  const t = useTranslations("chat.thread");
  const isMobile = useIsMobile();
  const panelRef = useRef<HTMLElement>(null);
  const openerRef = useRef<HTMLElement>(null);

  // By title: another panel takes the place of this one without a new mount.
  useEffect(() => {
    if (document.activeElement?.matches(OPEN_PANEL_BUTTON)) panelRef.current?.focus();
  }, [title]);

  const closeAndReturnFocus = () => {
    // Read before closing: afterwards the button no longer says that its panel is open.
    const opener = returnFocusRef?.current ?? document.querySelector<HTMLElement>(OPEN_PANEL_BUTTON);
    onClose();
    opener?.focus();
  };
  const onKeyDown = (event: KeyboardEvent<HTMLElement>) => {
    if (event.key !== "Escape" || event.defaultPrevented) return;
    // A menu of the panel stands outside it in the page, but its keys arrive here as well.
    if (!(event.target instanceof Node) || !event.currentTarget.contains(event.target)) return;
    event.preventDefault();
    closeAndReturnFocus();
  };

  const bar = (
    <div className="flex shrink-0 items-center gap-1 px-2 pt-2.5 pb-1.5">
      <ChatPanelHeading as="h2">{title}</ChatPanelHeading>
      <button type="button" onClick={isMobile ? onClose : closeAndReturnFocus} aria-label={t("close")} className={chatToolButtonClass()}>
        <X aria-hidden className="size-4" strokeWidth={1.7} />
      </button>
    </div>
  );
  const body = <div className="flex min-h-0 flex-1 flex-col overflow-y-auto px-2 pb-2.5">{children}</div>;

  if (isMobile) {
    return (
      <Sheet open onOpenChange={(open) => !open && onClose()}>
        <SheetContent
          {...{ [CHAT_SIDE_PANEL_ATTRIBUTE]: "" }}
          side="right"
          showCloseButton={false}
          aria-describedby={undefined}
          onOpenAutoFocus={(event) => {
            openerRef.current = document.querySelector<HTMLElement>(OPEN_PANEL_BUTTON);
            const content = event.currentTarget;
            const field = content instanceof HTMLElement && content.querySelector<HTMLElement>("input[type=search]");
            if (!field) return;
            // The search opens ready to type.
            event.preventDefault();
            field.focus();
          }}
          // The sheet itself gives the focus back to its trigger only, which it does not have.
          onCloseAutoFocus={(event) => {
            event.preventDefault();
            // A thread that was picked in the panel may hold the focus by now.
            if (document.activeElement === document.body) openerRef.current?.focus();
          }}
          className={cn(CHAT_SIDE_SURFACE, "border-chat-border w-[min(100%,24rem)] gap-0 p-0 sm:max-w-none")}
        >
          <SheetTitle className="sr-only">{title}</SheetTitle>
          {bar}
          {body}
        </SheetContent>
      </Sheet>
    );
  }

  return (
    // Hidden below md until the phone check has run, so a phone never flashes the column.
    <aside
      {...{ [CHAT_SIDE_PANEL_ATTRIBUTE]: "" }}
      ref={panelRef}
      tabIndex={-1}
      aria-label={title}
      onKeyDown={onKeyDown}
      className={cn(
        CHAT_SIDE_SURFACE,
        "border-chat-border hidden min-h-0 shrink-0 flex-col border-l outline-none md:flex",
        "focus-visible:ring-chat-blue focus-visible:ring-2 focus-visible:ring-offset-0 focus-visible:ring-inset",
        narrow ? "w-[220px] pt-2.5" : "w-[360px]",
      )}
    >
      {!narrow && bar}
      {body}
    </aside>
  );
}
