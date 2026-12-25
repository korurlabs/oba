"use client";

import { useMemo } from "react";
import { useTranslations } from "next-intl";
import { ChevronRight, MessagesSquare } from "lucide-react";
import { usePathname } from "@oba/shared/libs/i18n/navigation";
import {
  Collapsible,
  CollapsibleContent,
  CollapsibleTrigger,
} from "@oba/ui/components/collapsible";
import {
  SidebarMenuAction,
  SidebarMenuBadge,
  SidebarMenuButton,
  SidebarMenuItem,
} from "@oba/ui/sky/sidebar";
import { cn } from "@oba/ui/lib/utils";
import { Badge } from "@oba/ui/sky/badge";
import { ChatChannelList } from "@/features/chat/components/chat-channel-list";
import { useChatChannelOrder } from "@/features/chat/hooks/use-chat-channel-order";
import { CHATS_PATH } from "@/features/chat/lib/chat-route";
import { useSidebarSectionOpen } from "@/hooks/use-sidebar-section-open";
import { HoverPrefetchLink } from "./hover-prefetch-link";
import { useSidebarContext } from "./sidebar-context";
import { useChatUnreadCount } from "./sidebar-chat-unread";
import { BADGE_MAX, SIDEBAR_ROW_CLASS, SIDEBAR_ROW_TRAILING_CLASS } from "./sidebar-row";
import { isChatShut, useChatAccess } from "./use-chat-access";

const CHAT_CHANNELS_OPEN_STORAGE_KEY = "chat-sidebar-channels-open";

interface UnreadBadge {
  /** The count as shown: "7", or "99+" above 99. */
  shownCount: string;
  /** What the shown count means, for screen readers and the rail's tooltip; undefined when nothing is unread. */
  countLabel: string | undefined;
}

/** The shared unread count of some channels, with its label for screen readers and the rail's tooltip. */
function useChannelsUnreadBadge(channelIds: ReadonlySet<string>): UnreadBadge {
  const t = useTranslations("sidebar");
  const { count, mentions, shownCount } = useChatUnreadCount(channelIds);

  let countLabel: string | undefined;
  if (count === 0) countLabel = undefined;
  else if (mentions > BADGE_MAX) countLabel = t("unreadMentionsCapped", { count: shownCount, mentions: BADGE_MAX });
  else if (mentions > 0) countLabel = t("unreadMentions", { count: shownCount, mentions });
  else countLabel = t("unread", { count: shownCount });
  return { shownCount, countLabel };
}

/** The red count of a row, and the dot on its icon that stands in for it in the collapsed rail. */
function RowUnreadBadge({ shownCount, className }: { shownCount: string; className?: string }) {
  return (
    <>
      <SidebarMenuBadge aria-hidden className={cn(SIDEBAR_ROW_TRAILING_CLASS, className)}>
        <Badge variant="destructive" className="h-5 min-w-5 justify-center px-1.5 py-0 font-mono text-[11px] tabular-nums">
          {shownCount}
        </Badge>
      </SidebarMenuBadge>
      <span
        aria-hidden
        className="bg-destructive ring-sidebar pointer-events-none absolute top-1 left-5 hidden size-2 ring-2 group-data-[collapsible=icon]:block"
      />
    </>
  );
}

/**
 * The "Chats" row with the GENERAL channels under it. The name opens the chat view; the
 * chevron opens and closes the channel list without navigating. The list
 * starts open, and the reader's choice is remembered in this browser.
 *
 * Built from the menu primitives rather than `SidebarItem`, because the chevron
 * and the list have to sit inside the row's own menu item. The row's badge
 * counts the listed channels only, so a closed list still shows that something
 * is new there; the collapsed rail hides the chevron and the list and shows
 * the dot, as for any other row.
 */
export function ChatNavItem() {
  const t = useTranslations("sidebar");
  const pathname = usePathname();
  const { closeMobile } = useSidebarContext();
  const [open, setOpen] = useSidebarSectionOpen(CHAT_CHANNELS_OPEN_STORAGE_KEY);
  const { listedChannels } = useChatChannelOrder();
  // No organization, or Chat closed in it: the channel list is never loaded, so it is not shown at all.
  const chatClosed = isChatShut(useChatAccess());

  const listedIds = useMemo<ReadonlySet<string>>(
    () => new Set(listedChannels.map((channel) => channel.id)),
    [listedChannels]
  );
  const { shownCount, countLabel } = useChannelsUnreadBadge(listedIds);

  // `/chats` and the channels under it.
  const isActive = pathname === CHATS_PATH || pathname.startsWith(`${CHATS_PATH}/`);
  const label = t("chats");

  return (
    <Collapsible asChild open={open} onOpenChange={setOpen}>
      <SidebarMenuItem>
        <SidebarMenuButton
          asChild
          isActive={isActive}
          tooltip={countLabel ? `${label} (${countLabel})` : label}
          className={cn(SIDEBAR_ROW_CLASS, countLabel && "group-has-data-[sidebar=menu-action]/menu-item:pr-14")}
        >
          <HoverPrefetchLink href={CHATS_PATH} onClick={closeMobile}>
            <MessagesSquare />
            <span>
              {label}
              {countLabel && <span className="sr-only">, {countLabel}</span>}
            </span>
          </HoverPrefetchLink>
        </SidebarMenuButton>
        {countLabel && <RowUnreadBadge shownCount={shownCount} className="right-7" />}
        <CollapsibleTrigger asChild>
          <SidebarMenuAction
            aria-label={t(open ? "hideChannels" : "showChannels")}
            className={SIDEBAR_ROW_TRAILING_CLASS}
          >
            <ChevronRight className={cn("transition-transform", open && "rotate-90")} />
          </SidebarMenuAction>
        </CollapsibleTrigger>
        {/* The GENERAL channels, in the reader's order; hidden in the collapsed rail. */}
        <CollapsibleContent>{!chatClosed && <ChatChannelList />}</CollapsibleContent>
      </SidebarMenuItem>
    </Collapsible>
  );
}
