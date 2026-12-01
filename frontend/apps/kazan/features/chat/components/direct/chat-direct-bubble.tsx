"use client";

import { useCallback, useEffect, useRef, useState, type KeyboardEvent, type PointerEvent } from "react";
import { createPortal } from "react-dom";
import { useTranslations } from "next-intl";
import { MessageCircle } from "lucide-react";
import { cn } from "@oba/ui/lib/utils";
import { useChatDirectUnread } from "../../hooks/use-chat-direct";
import { useChatOrganizationId } from "../../hooks/use-chat-messages";
import {
  chatPanelPlacement,
  clampChatBubble,
  defaultChatBubble,
  isChatBubbleDrag,
  parseChatBubblePosition,
  type ChatPoint,
  type ChatSize,
} from "../../lib/chat-direct";
import { chatDirectPanel, useChatDirectPanel } from "../../lib/chat-direct-panel";
import { CHAT_UNREAD_CAP } from "../../schemas";
import { ChatDirectPanel } from "./chat-direct-panel";

/** The bubble is a circle of this size. */
const BUBBLE: ChatSize = { width: 52, height: 52 };
/** The panel's size on a window that has room for it. */
const PANEL: ChatSize = { width: 384, height: 580 };
/** Where the bubble's place is kept, per browser. */
const POSITION_KEY = "kazan.chat.direct-bubble";
/** How far an arrow key moves the bubble while Alt is held. */
const KEY_STEP = 24;

function viewport(): ChatSize {
  return { width: window.innerWidth, height: window.innerHeight };
}

function storedPosition(): ChatPoint {
  let raw: string | null = null;
  try {
    raw = window.localStorage.getItem(POSITION_KEY);
  } catch {
    // Storage refused (a private window): the bubble starts in its corner.
  }
  const stored = parseChatBubblePosition(raw);
  return stored ? clampChatBubble(stored, BUBBLE, viewport()) : defaultChatBubble(BUBBLE, viewport());
}

function storePosition(position: ChatPoint): void {
  try {
    window.localStorage.setItem(POSITION_KEY, JSON.stringify(position));
  } catch {
    // Storage refused: the bubble keeps its place until the page reloads.
  }
}

/**
 * The direct messages on every Kazan page: a round button with the message
 * icon and the unread count, and the panel it opens with the inbox, a
 * conversation, a new message and a group's info.
 *
 * The bubble can be dragged anywhere, so it never sits on what the reader
 * needs; a press that moves less than a few pixels is a click. Its place is
 * kept in this browser and kept inside the window when it shrinks. With Alt
 * held the arrow keys move it, so it can be moved without a pointer. The
 * panel opens towards the side of the window with more room.
 */
export function ChatDirectBubble() {
  const orgId = useChatOrganizationId();
  const [mounted, setMounted] = useState(false);
  useEffect(() => setMounted(true), []);
  // Nothing to show before the browser is known or outside an organization.
  if (!mounted || !orgId) return null;
  return createPortal(<Bubble />, document.body);
}

function Bubble() {
  const t = useTranslations("chat.direct");
  const { open, view } = useChatDirectPanel();
  const { total } = useChatDirectUnread();
  const [position, setPosition] = useState<ChatPoint>(storedPosition);
  const [window_, setWindow] = useState<ChatSize>(viewport);
  const dragRef = useRef<{ pointerId: number; start: ChatPoint; offset: ChatPoint; moved: boolean } | null>(null);
  const draggedRef = useRef(false);
  const buttonRef = useRef<HTMLButtonElement>(null);

  // A smaller window keeps the bubble inside it.
  useEffect(() => {
    const onResize = () => {
      setWindow(viewport());
      setPosition((current) => clampChatBubble(current, BUBBLE, viewport()));
    };
    window.addEventListener("resize", onResize);
    return () => window.removeEventListener("resize", onResize);
  }, []);

  const moveTo = useCallback((next: ChatPoint, keep: boolean) => {
    const clamped = clampChatBubble(next, BUBBLE, viewport());
    setPosition(clamped);
    if (keep) storePosition(clamped);
  }, []);

  const onPointerDown = (event: PointerEvent<HTMLButtonElement>) => {
    if (event.button !== 0) return;
    draggedRef.current = false;
    dragRef.current = {
      pointerId: event.pointerId,
      start: { x: event.clientX, y: event.clientY },
      offset: { x: event.clientX - position.x, y: event.clientY - position.y },
      moved: false,
    };
    event.currentTarget.setPointerCapture(event.pointerId);
  };

  const onPointerMove = (event: PointerEvent<HTMLButtonElement>) => {
    const drag = dragRef.current;
    if (!drag || drag.pointerId !== event.pointerId) return;
    const current = { x: event.clientX, y: event.clientY };
    if (!drag.moved && !isChatBubbleDrag(drag.start, current)) return;
    drag.moved = true;
    moveTo({ x: current.x - drag.offset.x, y: current.y - drag.offset.y }, false);
  };

  const onPointerUp = (event: PointerEvent<HTMLButtonElement>) => {
    const drag = dragRef.current;
    if (!drag || drag.pointerId !== event.pointerId) return;
    dragRef.current = null;
    if (drag.moved) {
      // The click that follows a drag must not open or close the panel.
      draggedRef.current = true;
      moveTo({ x: event.clientX - drag.offset.x, y: event.clientY - drag.offset.y }, true);
    }
  };

  const onClick = () => {
    if (draggedRef.current) {
      draggedRef.current = false;
      return;
    }
    chatDirectPanel.toggle();
  };

  const onKeyDown = (event: KeyboardEvent<HTMLButtonElement>) => {
    if (!event.altKey) return;
    const step: Record<string, ChatPoint> = {
      ArrowLeft: { x: -KEY_STEP, y: 0 },
      ArrowRight: { x: KEY_STEP, y: 0 },
      ArrowUp: { x: 0, y: -KEY_STEP },
      ArrowDown: { x: 0, y: KEY_STEP },
    };
    const delta = step[event.key];
    if (!delta) return;
    event.preventDefault();
    moveTo({ x: position.x + delta.x, y: position.y + delta.y }, true);
  };

  const badge = total > CHAT_UNREAD_CAP - 1 ? "99+" : String(total);
  const label = total > 0 ? t("bubbleUnread", { count: total }) : t("bubble");
  const panelAt = chatPanelPlacement({ ...position, ...BUBBLE }, PANEL, window_);

  return (
    <>
      {open && (
        <ChatDirectPanel
          view={view}
          style={{ left: panelAt.x, top: panelAt.y, width: panelAt.width, height: panelAt.height }}
          onClose={() => {
            chatDirectPanel.close();
            buttonRef.current?.focus();
          }}
        />
      )}
      <button
        ref={buttonRef}
        type="button"
        aria-label={label}
        aria-expanded={open}
        aria-keyshortcuts="Alt+ArrowUp Alt+ArrowDown Alt+ArrowLeft Alt+ArrowRight"
        title={t("bubbleHint")}
        onPointerDown={onPointerDown}
        onPointerMove={onPointerMove}
        onPointerUp={onPointerUp}
        onPointerCancel={() => (dragRef.current = null)}
        onClick={onClick}
        onKeyDown={onKeyDown}
        style={{ left: position.x, top: position.y, width: BUBBLE.width, height: BUBBLE.height }}
        className={cn(
          "fixed z-50 flex touch-none items-center justify-center rounded-full select-none",
          "bg-primary text-primary-foreground shadow-lg transition-[box-shadow,transform] duration-150",
          "hover:shadow-xl focus-visible:ring-ring focus-visible:ring-2 focus-visible:ring-offset-2 focus-visible:outline-none",
          "active:scale-95 motion-reduce:transition-none",
          open && "ring-primary/30 ring-4",
        )}
        data-testid="chat-direct-bubble"
      >
        <MessageCircle className="h-6 w-6" aria-hidden />
        {total > 0 && (
          <span
            aria-hidden
            className="bg-destructive text-destructive-foreground ring-background absolute -top-1 -right-1 flex h-5 min-w-5 items-center justify-center rounded-full px-1 text-[11px] font-semibold tabular-nums ring-2"
          >
            {badge}
          </span>
        )}
      </button>
    </>
  );
}
