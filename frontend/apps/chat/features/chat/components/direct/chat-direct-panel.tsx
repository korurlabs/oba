"use client";

import { useEffect, useRef, type CSSProperties, type KeyboardEvent } from "react";
import { useTranslations } from "next-intl";
import { cn } from "@oba/ui/lib/utils";
import type { ChatDirectView } from "../../lib/chat-direct-panel";
import { ChatDirectConversation } from "./chat-direct-conversation";
import { ChatDirectGroupInfo } from "./chat-direct-group-info";
import { ChatDirectInbox } from "./chat-direct-inbox";
import { ChatDirectPeoplePicker } from "./chat-direct-people-picker";

interface ChatDirectPanelProps {
  view: ChatDirectView;
  style: CSSProperties;
  onClose: () => void;
}

/**
 * The floating panel of the direct messages: one view at a time, each with
 * its own header. Escape closes it when nothing inside (a menu, a dialog, the
 * composer's suggestions) takes Escape first.
 */
export function ChatDirectPanel({ view, style, onClose }: ChatDirectPanelProps) {
  const t = useTranslations("chat.direct");
  const panelRef = useRef<HTMLDivElement>(null);

  // The panel takes focus when it opens, so the keyboard starts inside it.
  useEffect(() => {
    const panel = panelRef.current;
    if (panel && !panel.contains(document.activeElement)) panel.focus();
  }, []);

  const onKeyDown = (event: KeyboardEvent<HTMLDivElement>) => {
    if (event.key === "Escape" && !event.defaultPrevented) {
      event.stopPropagation();
      onClose();
    }
  };

  return (
    <div
      ref={panelRef}
      role="dialog"
      aria-label={t("panelLabel")}
      tabIndex={-1}
      onKeyDown={onKeyDown}
      style={style}
      className={cn(
        "bg-background border-border fixed z-50 flex flex-col overflow-hidden border shadow-2xl outline-none",
        "animate-in fade-in-0 zoom-in-95 duration-150 motion-reduce:animate-none",
      )}
      data-testid="chat-direct-panel"
    >
      {view.kind === "inbox" && <ChatDirectInbox onClose={onClose} />}
      {view.kind === "conversation" && (
        <ChatDirectConversation
          key={`${view.id}:${view.messageId ?? ""}`}
          channelId={view.id}
          jumpTo={view.messageId ?? null}
          onClose={onClose}
        />
      )}
      {view.kind === "new" && <ChatDirectPeoplePicker mode={{ kind: "new" }} onClose={onClose} />}
      {view.kind === "add" && <ChatDirectPeoplePicker mode={{ kind: "add", channelId: view.id }} onClose={onClose} />}
      {view.kind === "info" && <ChatDirectGroupInfo key={view.id} channelId={view.id} onClose={onClose} />}
    </div>
  );
}
