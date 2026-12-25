"use client";

import type { ReactNode } from "react";
import { useTranslations } from "next-intl";
import { MessageCircle, Plus } from "lucide-react";
import { cn } from "@oba/ui/lib/utils";
import { useChatDirectUnread } from "../hooks/use-chat-direct";
import { useChatUnread } from "../hooks/use-mark-read";
import { CHAT_PRIVATE_SPACE, chatSpaceInitials, chatSpaceUnread } from "../lib/chat-space";
import { CHAT_UNREAD_CAP, type ChatSpaceResponse } from "../schemas";

interface ChatSpaceRailProps {
  spaces: readonly ChatSpaceResponse[];
  activeSpaceId: string;
  onSelect: (spaceId: string) => void;
  /** Opens the new space dialog; given for OWNER and ADMIN only. */
  onCreate?: () => void;
}

/**
 * The narrow column of spaces at the far left of the menu: the private space
 * (direct messages and group chats) on top, then the reader's spaces in the
 * organization's order. Each entry shows a dot for unread messages and a
 * count for notifications. An OWNER or ADMIN sees every space; one they do
 * not read is dimmed, and creates spaces from the button at its foot.
 */
export function ChatSpaceRail({ spaces, activeSpaceId, onSelect, onCreate }: ChatSpaceRailProps) {
  const t = useTranslations("chat.spaces");
  const { data: unread } = useChatUnread();
  const direct = useChatDirectUnread();

  return (
    <nav aria-label={t("railLabel")} className="border-border flex w-14 shrink-0 flex-col items-center gap-2 border-r py-1">
      <RailButton
        label={t("private")}
        active={activeSpaceId === CHAT_PRIVATE_SPACE}
        unread={direct.total}
        mentions={direct.total}
        onClick={() => onSelect(CHAT_PRIVATE_SPACE)}
      >
        <MessageCircle className="size-5" />
      </RailButton>
      <span aria-hidden className="bg-border h-px w-8" />
      {spaces.map((space) => {
        const counts = chatSpaceUnread(unread, space.id);
        return (
          <RailButton
            key={space.id}
            label={space.member ? space.name : `${space.name} (${t("notMember")})`}
            active={activeSpaceId === space.id}
            dimmed={!space.member}
            unread={counts.unread}
            mentions={counts.mentions}
            onClick={() => onSelect(space.id)}
          >
            {chatSpaceInitials(space.name)}
          </RailButton>
        );
      })}
      {onCreate && (
        <button
          type="button"
          aria-label={t("create")}
          title={t("create")}
          onClick={onCreate}
          className="border-border text-muted-foreground hover:text-foreground hover:bg-accent flex size-10 shrink-0 items-center justify-center rounded-lg border border-dashed"
        >
          <Plus className="size-4" />
        </button>
      )}
    </nav>
  );
}

function RailButton({
  label,
  active,
  dimmed = false,
  unread,
  mentions,
  onClick,
  children,
}: {
  label: string;
  active: boolean;
  dimmed?: boolean;
  unread: number;
  mentions: number;
  onClick: () => void;
  children: ReactNode;
}) {
  const t = useTranslations("chat.channels");
  const shown = mentions >= CHAT_UNREAD_CAP ? `${CHAT_UNREAD_CAP - 1}+` : String(mentions);
  let countLabel = "";
  if (mentions > 0) countLabel = t("unreadMentions", { count: unread, mentions });
  else if (unread > 0) countLabel = t("unread", { count: unread });

  return (
    <button
      type="button"
      aria-current={active ? "true" : undefined}
      aria-label={countLabel ? `${label}, ${countLabel}` : label}
      title={label}
      onClick={onClick}
      className={cn(
        "relative flex size-10 shrink-0 items-center justify-center rounded-lg text-sm font-semibold transition-colors",
        active
          ? "bg-primary text-primary-foreground"
          : "bg-muted text-foreground hover:bg-accent hover:text-accent-foreground",
        dimmed && !active && "opacity-60",
      )}
    >
      {children}
      {mentions > 0 ? (
        <span
          aria-hidden
          className="bg-destructive text-destructive-foreground ring-sidebar absolute -right-1 -bottom-1 flex h-4 min-w-4 items-center justify-center rounded-sm px-1 font-mono text-[10px] tabular-nums ring-2"
        >
          {shown}
        </span>
      ) : (
        unread > 0 && (
          <span aria-hidden className="bg-foreground ring-sidebar absolute -top-0.5 -right-0.5 size-2 rounded-full ring-2" />
        )
      )}
    </button>
  );
}
