"use client";

import type { ReactNode } from "react";
import { useTranslations } from "next-intl";
import { MessageCircle, Plus } from "lucide-react";
import { cn } from "@oba/ui/lib/utils";
import { Tooltip, TooltipContent, TooltipTrigger } from "@oba/ui/sky/tooltip";
import { useChatDirectUnread } from "../hooks/use-chat-direct";
import { useChatUnread } from "../hooks/use-mark-read";
import { CHAT_PRIVATE_SPACE, chatSpaceInitials, chatSpaceUnread } from "../lib/chat-space";
import type { ChatSpaceResponse } from "../schemas";
import { ChatCountBadge } from "./chat-count-badge";

interface ChatSpaceRailProps {
  spaces: readonly ChatSpaceResponse[];
  activeSpaceId: string;
  onSelect: (spaceId: string) => void;
  /** Opens the new space dialog; given for OWNER and ADMIN only. */
  onCreate?: () => void;
}

/**
 * The narrow column of spaces at the far left of the window: the private
 * space (direct messages and group chats) on top, then the reader's spaces in
 * the organization's order. The space in view is a blue square with a pill at
 * the window's edge; a red count says how many notifications a space holds,
 * and a short pill that it has unread messages without any. An OWNER or ADMIN sees every space; one they do
 * not read is dimmed, and creates spaces from the button at its foot.
 */
export function ChatSpaceRail({ spaces, activeSpaceId, onSelect, onCreate }: ChatSpaceRailProps) {
  const t = useTranslations("chat.spaces");
  const { data: unread } = useChatUnread();
  const direct = useChatDirectUnread();

  return (
    <nav
      aria-label={t("railLabel")}
      className="bg-chat-rail border-chat-border flex w-16 shrink-0 flex-col items-center gap-2.5 overflow-x-hidden overflow-y-auto border-r py-3.5 [scrollbar-width:none]"
    >
      <RailSpace
        label={t("private")}
        active={activeSpaceId === CHAT_PRIVATE_SPACE}
        unread={direct.total}
        mentions={direct.total}
        onClick={() => onSelect(CHAT_PRIVATE_SPACE)}
      >
        <MessageCircle className="size-[18px]" strokeWidth={1.6} />
      </RailSpace>
      <span aria-hidden className="my-[3px] flex w-8 shrink-0 items-center gap-1">
        <span className="bg-chat-border h-px flex-1" />
        <span className="border-chat-label size-1 border" />
        <span className="bg-chat-border h-px flex-1" />
      </span>
      {spaces.map((space) => {
        const counts = chatSpaceUnread(unread, space.id);
        return (
          <RailSpace
            key={space.id}
            label={space.member ? space.name : `${space.name} (${t("notMember")})`}
            active={activeSpaceId === space.id}
            dimmed={!space.member}
            unread={counts.unread}
            mentions={counts.mentions}
            onClick={() => onSelect(space.id)}
          >
            {chatSpaceInitials(space.name)}
          </RailSpace>
        );
      })}
      {onCreate && (
        <RailTile label={t("create")} name={t("create")} onClick={onCreate}>
          <Plus className="size-[18px]" strokeWidth={1.6} />
        </RailTile>
      )}
    </nav>
  );
}

function RailSpace({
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
  let countLabel = "";
  if (mentions > 0) countLabel = t("unreadMentions", { count: unread, mentions });
  else if (unread > 0) countLabel = t("unread", { count: unread });

  return (
    <div className="group/space relative flex w-16 shrink-0 justify-center">
      <span
        aria-hidden
        className={cn(
          "absolute left-0 w-[3px] rounded-r-[2px] transition-all duration-150",
          active
            ? "bg-chat-blue shadow-chat-pill top-1 h-8"
            : "group-hover/space:bg-chat-strong top-4 h-2 group-hover/space:top-2.5 group-hover/space:h-5",
          !active && unread > 0 && mentions === 0 && "bg-chat-strong",
        )}
      />
      <RailTile
        label={label}
        name={countLabel ? `${label}, ${countLabel}` : label}
        active={active}
        dimmed={dimmed}
        onClick={onClick}
      >
        {children}
      </RailTile>
      {mentions > 0 && (
        <ChatCountBadge count={mentions} className="ring-chat-rail absolute right-[9px] -bottom-[3px] ring-3" />
      )}
    </div>
  );
}

/** A round button of the rail; the space in view, and one under the pointer, is a rounded square. */
function RailTile({
  label,
  name,
  active = false,
  dimmed = false,
  onClick,
  children,
}: {
  /** Shown beside the button on hover and focus. */
  label: string;
  /** What a screen reader hears. */
  name: string;
  active?: boolean;
  dimmed?: boolean;
  onClick: () => void;
  children: ReactNode;
}) {
  return (
    <Tooltip>
      <TooltipTrigger asChild>
        <button
          type="button"
          aria-current={active ? "true" : undefined}
          aria-label={name}
          onClick={onClick}
          className={cn(
            "grid size-10 shrink-0 cursor-pointer place-items-center border font-mono text-[12.5px] font-medium tracking-[0.04em] transition-[border-radius,background-color,box-shadow] duration-150",
            active
              ? "border-chat-blue bg-chat-blue text-chat-ink shadow-chat-tile rounded-xl"
              : "border-chat-border bg-chat-tile text-chat-tile-foreground hover:border-chat-chip-border hover:bg-chat-active hover:text-chat-link rounded-[20px] hover:rounded-xl",
            dimmed && !active && "opacity-60",
          )}
        >
          {children}
        </button>
      </TooltipTrigger>
      <TooltipContent
        side="right"
        sideOffset={8}
        className="border-chat-border bg-chat-menu text-chat-foreground shadow-chat-menu rounded-[3px] border px-[9px] py-[5px] text-[12.5px] font-medium [&_svg]:hidden!"
      >
        {label}
      </TooltipContent>
    </Tooltip>
  );
}
