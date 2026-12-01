"use client";

import { useEffect, useState } from "react";
import { useTranslations } from "next-intl";
import { MessageCircle } from "lucide-react";
import { Button } from "@/components/ui/button";
import { useChatDirectUnread } from "../../hooks/use-chat-direct";
import { useChatOrganizationId } from "../../hooks/use-chat-messages";
import { chatDirectPanel, useChatDirectPanel } from "../../lib/chat-direct-panel";
import { CHAT_UNREAD_CAP } from "../../schemas";

/** Marks the toolbar entry, under which the pinned panel opens. */
export const CHAT_DIRECT_TOOLBAR_ATTRIBUTE = "data-chat-direct-toolbar";

/**
 * The direct messages pinned to the top bar: an icon button beside the app
 * switcher, styled as it is, with the unread count on the icon. It toggles
 * the panel, which opens under it. Shown only while pinned.
 */
export function ChatDirectToolbarButton() {
  const t = useTranslations("chat.direct");
  const orgId = useChatOrganizationId();
  const { open, pinned } = useChatDirectPanel();
  const { total } = useChatDirectUnread();
  const [mounted, setMounted] = useState(false);
  useEffect(() => setMounted(true), []);
  if (!mounted || !orgId || !pinned) return null;

  const badge = total > CHAT_UNREAD_CAP - 1 ? "99+" : String(total);
  const label = total > 0 ? t("bubbleUnread", { count: total }) : t("bubble");
  return (
    <Button
      variant="ghost"
      size="icon"
      {...{ [CHAT_DIRECT_TOOLBAR_ATTRIBUTE]: "" }}
      data-state={open ? "open" : "closed"}
      onClick={() => chatDirectPanel.toggle()}
      aria-expanded={open}
      aria-label={label}
      title={t("title")}
      className="data-[state=open]:bg-muted relative h-8 w-8 cursor-pointer"
      data-testid="chat-direct-toolbar"
    >
      <MessageCircle className="h-4 w-4" aria-hidden />
      {total > 0 && (
        <span
          aria-hidden
          className="bg-destructive text-destructive-foreground ring-background absolute -top-1 -right-1 flex h-4 min-w-4 items-center justify-center rounded-full px-1 text-[10px] font-semibold tabular-nums ring-2"
        >
          {badge}
        </span>
      )}
    </Button>
  );
}
