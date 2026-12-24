"use client";

import { Bell } from "lucide-react";
import { useTranslations } from "next-intl";
import { useId } from "react";
import { Button } from "@oba/ui/components/button";
import { OPS_GRID_SHADOW, OPS_GRID_SURFACE } from "@oba/ui/components/ops-grid";
import { Popover, PopoverContent, PopoverTrigger } from "@oba/ui/components/popover";
import { cn } from "@oba/ui/lib/utils";

import { useInboxUnreadCount, useMarkAllInboxRead } from "../hooks/use-inbox";
import { useLogInboxFailure } from "../hooks/use-log-inbox-failure";
import { useOpenNotification } from "../hooks/use-open-notification";
import { inboxBadgeText } from "../lib/badge-text";
import { InboxPanel } from "./inbox-panel";

export interface InboxBellProps {
  /** The organization whose inbox is shown; null or "" renders nothing. */
  organizationId: string | null;
  /** Applied to the trigger. */
  className?: string;
}

/**
 * The bell with the member's unread count, and a popover with the newest
 * notifications. The key starts afresh on an organization switch: the popover
 * closes and a pending opening of the previous organization is cancelled.
 */
export function InboxBell({ organizationId, className }: InboxBellProps) {
  if (!organizationId) {
    return null;
  }
  return (
    <InboxBellMenu key={organizationId} organizationId={organizationId} className={className} />
  );
}

function InboxBellMenu({
  organizationId,
  className,
}: {
  organizationId: string;
  className?: string;
}) {
  const t = useTranslations("inbox");
  const headingId = useId();
  const { data, error, isError, isSuccess } = useInboxUnreadCount(organizationId);
  useLogInboxFailure("[InboxBell] loading the unread count failed:", error, isSuccess);
  // Both live here and not in the panel, so that closing the popover neither
  // cancels an opening nor forgets that a request is pending.
  const { open, markRead } = useOpenNotification(organizationId);
  const markAllRead = useMarkAllInboxRead();
  // An older count is hidden after a failure, because it may be wrong by now.
  const badge = isError || !data ? null : inboxBadgeText(data.unreadCount);

  return (
    <Popover>
      <PopoverTrigger asChild>
        <Button
          variant="ghost"
          size="icon"
          className={cn("data-[state=open]:bg-muted relative h-8 w-8 cursor-pointer", className)}
          aria-label={badge && data ? t("bellUnread", { count: data.unreadCount }) : t("title")}
          title={t("title")}
        >
          <Bell className="h-4 w-4" aria-hidden />
          {badge && (
            <span
              aria-hidden
              className="bg-destructive text-destructive-foreground ring-background absolute -top-1 -right-1 flex h-4 min-w-4 items-center justify-center rounded-full px-1 text-[10px] font-semibold tabular-nums ring-2"
            >
              {badge}
            </span>
          )}
        </Button>
      </PopoverTrigger>
      <PopoverContent
        align="end"
        sideOffset={8}
        aria-labelledby={headingId}
        className={cn(OPS_GRID_SURFACE, OPS_GRID_SHADOW, "w-[min(24rem,calc(100vw-2rem))] p-0")}
      >
        <InboxPanel
          organizationId={organizationId}
          headingId={headingId}
          unreadCount={data?.unreadCount}
          onOpen={open}
          onMarkRead={markRead}
          onMarkAllRead={() => markAllRead.mutate({ organizationId })}
          isMarkingAll={markAllRead.isPending}
        />
      </PopoverContent>
    </Popover>
  );
}
