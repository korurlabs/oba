"use client";

import { useMemo } from "react";
import { useTranslations } from "next-intl";
import type { LucideIcon } from "lucide-react";
import { usePathname } from "@oba/shared/libs/i18n/navigation";
import {
  SidebarMenuBadge,
  SidebarMenuButton,
  SidebarMenuItem,
} from "@oba/ui/sky/sidebar";
import { cn } from "@oba/ui/lib/utils";
import { Badge } from "@oba/ui/sky/badge";
import { useChatChannels } from "@/features/chat/hooks/use-chat-channels";
import { chatChannelPath } from "@/features/chat/lib/chat-route";
import type { ChatChannelPurpose } from "@/features/chat/schemas";
import { HoverPrefetchLink } from "./hover-prefetch-link";
import { useSidebarContext } from "./sidebar-context";
import { useChatUnreadCount } from "./sidebar-chat-unread";
import { BADGE_MAX, SIDEBAR_ROW_CLASS, SIDEBAR_ROW_TRAILING_CLASS } from "./sidebar-item";

const NO_CHANNEL_IDS: ReadonlySet<string> = new Set<string>();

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
  else if (mentions > BADGE_MAX) countLabel = t("updatesUnreadMentionsCapped", { count: shownCount, mentions: BADGE_MAX });
  else if (mentions > 0) countLabel = t("updatesUnreadMentions", { count: shownCount, mentions });
  else countLabel = t("updatesUnread", { count: shownCount });
  return { shownCount, countLabel };
}

/** The red count of a row, and the dot on its icon that stands in for it in the collapsed rail. */
function RowUnreadBadge({ shownCount }: { shownCount: string }) {
  return (
    <>
      <SidebarMenuBadge aria-hidden className={SIDEBAR_ROW_TRAILING_CLASS}>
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

interface ChatChannelNavItemProps {
  /** A purpose that one live channel of the organization holds at most. */
  purpose: ChatChannelPurpose;
  label: string;
  icon: LucideIcon;
}

/**
 * A root row that opens the one channel holding `purpose` (the daily updates,
 * the pull requests channel), so the channels the team reads every day are
 * one click away. The label is fixed rather than the channel's name, so an
 * admin's rename does not move the row's meaning. The row is left out while
 * no live channel holds the purpose, and while the channel list loads or
 * failed to load.
 *
 * The row is active on its channel's path and on the screens under it: the
 * daily update screens under `/daily-updates`, the pull request share screens
 * under `/pull-requests`.
 */
export function ChatChannelNavItem({ purpose, label, icon: Icon }: ChatChannelNavItemProps) {
  const pathname = usePathname();
  const { closeMobile } = useSidebarContext();
  const { data: channels } = useChatChannels();
  const holder = channels?.find((channel) => channel.purpose === purpose);
  const holderIds = useMemo<ReadonlySet<string>>(
    () => (holder ? new Set([holder.id]) : NO_CHANNEL_IDS),
    [holder]
  );
  const { shownCount, countLabel } = useChannelsUnreadBadge(holderIds);

  if (!holder) return null;

  const path = chatChannelPath(holder);
  const isActive = pathname === path || pathname.startsWith(`${path}/`);

  return (
    <SidebarMenuItem>
      <SidebarMenuButton
        asChild
        isActive={isActive}
        tooltip={countLabel ? `${label} (${countLabel})` : label}
        className={cn(SIDEBAR_ROW_CLASS, countLabel && "pr-9")}
      >
        <HoverPrefetchLink href={path} onClick={closeMobile}>
          <Icon />
          <span>
            {label}
            {countLabel && <span className="sr-only">, {countLabel}</span>}
          </span>
        </HoverPrefetchLink>
      </SidebarMenuButton>
      {countLabel && <RowUnreadBadge shownCount={shownCount} />}
    </SidebarMenuItem>
  );
}
