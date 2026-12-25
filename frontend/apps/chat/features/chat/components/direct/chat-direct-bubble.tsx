"use client";

import { useCallback, useEffect, useRef, useState, type KeyboardEvent, type PointerEvent } from "react";
import { createPortal } from "react-dom";
import { useTranslations } from "next-intl";
import { MessageCircle } from "lucide-react";
import { cn } from "@oba/ui/lib/utils";
import { useChatDirectUnread } from "../../hooks/use-chat-direct";
import { useChatOrganizationId } from "../../hooks/use-chat-messages";
import {
  chatBubbleAnchor,
  chatBubblePoint,
  chatPanelPlacement,
  defaultChatBubble,
  isChatBubbleDrag,
  parseChatBubbleAnchor,
  type ChatBubbleAnchor,
  type ChatPoint,
  type ChatSize,
} from "../../lib/chat-direct";
import { chatDirectPanel, useChatDirectPanel } from "../../lib/chat-direct-panel";
import { CHAT_UNREAD_CAP } from "../../schemas";
import { ChatDirectPanel } from "./chat-direct-panel";
import { CHAT_DIRECT_TOOLBAR_ATTRIBUTE } from "./chat-direct-toolbar-button";

/** The bubble is a circle of this size. */
const BUBBLE: ChatSize = { width: 52, height: 52 };
/** The panel's size on a window that has room for it. */
const PANEL: ChatSize = { width: 384, height: 580 };
/** Where the bubble's corner and distances are kept, per browser. */
const ANCHOR_KEY = "chat.direct-bubble-anchor";
/** How far an arrow key moves the bubble while Alt is held. */
const KEY_STEP = 24;

function viewport(): ChatSize {
  return { width: window.innerWidth, height: window.innerHeight };
}

function storedAnchor(): ChatBubbleAnchor {
  let raw: string | null = null;
  try {
    raw = window.localStorage.getItem(ANCHOR_KEY);
    // eslint-disable-next-line no-empty -- reason: storage refused (a private window): the bubble starts where it does on a first visit
  } catch {}
  return parseChatBubbleAnchor(raw) ?? chatBubbleAnchor(defaultChatBubble(BUBBLE, viewport()), BUBBLE, viewport());
}

function storeAnchor(anchor: ChatBubbleAnchor): void {
  try {
    window.localStorage.setItem(ANCHOR_KEY, JSON.stringify(anchor));
    // eslint-disable-next-line no-empty -- reason: storage refused (a private window): the bubble keeps its place until the page reloads
  } catch {}
}

/** The toolbar entry's box, which the pinned panel opens under; null when the top bar does not show it. */
function toolbarBox(): (ChatPoint & ChatSize) | null {
  const element = document.querySelector(`[${CHAT_DIRECT_TOOLBAR_ATTRIBUTE}]`);
  if (!element) return null;
  const box = element.getBoundingClientRect();
  return { x: box.left, y: box.top, width: box.width, height: box.height };
}

/**
 * The direct messages on every Chat page, floating as a round button with
 * the message icon and the unread count, or, once pinned, as "Messages" in
 * the top bar (see `ChatDirectToolbarButton`). Either opens the panel with
 * the inbox, a conversation, a new message and a group's info.
 *
 * The bubble can be dragged anywhere, so it never sits on what the reader
 * needs; a press that moves less than a few pixels is a click. Its place is
 * kept in this browser relative to its nearest corner of the window, so a
 * bubble left at the top right stays at the top right of a window of any
 * size, and it is always kept inside the window. With Alt held the arrow keys
 * move it. The panel opens towards the side with more room, or under the
 * toolbar entry when pinned.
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
  const { open, view, pinned } = useChatDirectPanel();
  const { total } = useChatDirectUnread();
  const [anchor, setAnchor] = useState<ChatBubbleAnchor>(storedAnchor);
  const [window_, setWindow] = useState<ChatSize>(viewport);
  // While a drag runs the bubble follows the pointer in pixels; it is anchored when dropped.
  const [dragPoint, setDragPoint] = useState<ChatPoint | null>(null);
  const [toolbar, setToolbar] = useState<(ChatPoint & ChatSize) | null>(null);
  const dragRef = useRef<{
    pointerId: number;
    start: ChatPoint;
    offset: ChatPoint;
    moved: boolean;
  } | null>(null);
  const draggedRef = useRef(false);
  const buttonRef = useRef<HTMLButtonElement>(null);

  useEffect(() => {
    const onResize = () => {
      setWindow(viewport());
      if (pinned) setToolbar(toolbarBox());
    };
    window.addEventListener("resize", onResize);
    return () => window.removeEventListener("resize", onResize);
  }, [pinned]);

  // The pinned panel is placed under the toolbar entry, measured whenever it opens.
  useEffect(() => {
    if (pinned && open) setToolbar(toolbarBox());
  }, [pinned, open]);

  const position = dragPoint ?? chatBubblePoint(anchor, BUBBLE, window_);

  const drop = useCallback((point: ChatPoint) => {
    const next = chatBubbleAnchor(point, BUBBLE, viewport());
    setAnchor(next);
    storeAnchor(next);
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
    setDragPoint({ x: current.x - drag.offset.x, y: current.y - drag.offset.y });
  };

  const onPointerUp = (event: PointerEvent<HTMLButtonElement>) => {
    const drag = dragRef.current;
    if (!drag || drag.pointerId !== event.pointerId) return;
    dragRef.current = null;
    if (drag.moved) {
      // The click that follows a drag must not open or close the panel.
      draggedRef.current = true;
      drop({ x: event.clientX - drag.offset.x, y: event.clientY - drag.offset.y });
    }
    setDragPoint(null);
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
    drop({ x: position.x + delta.x, y: position.y + delta.y });
  };

  // Pinned, the panel opens under the toolbar entry, or at the top right when the bar does not show it.
  const opener: ChatPoint & ChatSize = pinned
    ? (toolbar ?? { x: window_.width - 16, y: 16, width: 0, height: 40 })
    : { ...position, ...BUBBLE };
  const panelAt = chatPanelPlacement(opener, PANEL, window_);
  const badge = total > CHAT_UNREAD_CAP - 1 ? "99+" : String(total);
  const label = total > 0 ? t("bubbleUnread", { count: total }) : t("bubble");

  const close = () => {
    chatDirectPanel.close();
    if (pinned) {
      document.querySelector<HTMLElement>(`[${CHAT_DIRECT_TOOLBAR_ATTRIBUTE}]`)?.focus();
    } else {
      buttonRef.current?.focus();
    }
  };

  return (
    <>
      {open && (
        <ChatDirectPanel
          view={view}
          style={{ left: panelAt.x, top: panelAt.y, width: panelAt.width, height: panelAt.height }}
          onClose={close}
        />
      )}
      {!pinned && (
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
          onPointerCancel={() => {
            dragRef.current = null;
            setDragPoint(null);
          }}
          onClick={onClick}
          onKeyDown={onKeyDown}
          style={{ left: position.x, top: position.y, width: BUBBLE.width, height: BUBBLE.height }}
          className={cn(
            "fixed z-50 flex touch-none items-center justify-center rounded-full select-none",
            "bg-primary text-primary-foreground shadow-lg transition-[box-shadow,transform] duration-150",
            "focus-visible:ring-ring hover:shadow-xl focus-visible:ring-2 focus-visible:ring-offset-2 focus-visible:outline-none",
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
      )}
    </>
  );
}
