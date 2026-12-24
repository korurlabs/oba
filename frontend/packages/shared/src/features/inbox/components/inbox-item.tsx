"use client";

import { useFormatter, useTranslations } from "next-intl";
import type { MouseEvent } from "react";
import {
  OPS_GRID_ACCENT,
  OPS_GRID_HAIRLINE,
  OPS_GRID_HIGHLIGHT,
  OPS_GRID_ROW,
} from "@oba/ui/components/ops-grid";
import { cn } from "@oba/ui/lib/utils";

import { parseInstant } from "../../../lib/format-instant";
import { useDateFormat } from "../../../libs/i18n/use-date-format";
import { appPathUrl } from "../lib/app-path-url";
import { notificationMessage } from "../lib/notification-message";
import type { InboxNotification } from "../schemas";

/** The outline is drawn inside the row, because the scrolling list cuts off anything outside it. */
const ROW = cn(
  OPS_GRID_ROW,
  "flex w-full items-start text-start text-sm focus-visible:outline-2 focus-visible:-outline-offset-2 focus-visible:outline-ring"
);

/** The middle button, as `MouseEvent.button` numbers it. */
const MIDDLE_BUTTON = 1;

export interface InboxItemProps {
  notification: InboxNotification;
  /** The current time, shared by all rows. */
  now: Date;
  /** Marks the notification as read, then opens its link in the same tab. */
  onOpen: (id: string, url: string) => void;
  onMarkRead: (id: string) => void;
}

/** One notification: a link, or without a safe link a button that marks it as read. */
export function InboxItem({ notification, now, onOpen, onMarkRead }: InboxItemProps) {
  const t = useTranslations("inbox");
  const format = useFormatter();
  const { formatDateTime } = useDateFormat();
  const { id, createdAt } = notification;
  const isUnread = !notification.readAt;
  const url = appPathUrl(notification.app, notification.path);
  const { key, actor, subject } = notificationMessage(notification);
  const created = parseInstant(createdAt);
  const createdText = formatDateTime(createdAt);

  const content = (
    <>
      <span className="flex min-w-0 flex-1 flex-col gap-1">
        {isUnread && <span className="sr-only">{t("unread")}</span>}
        <span className={cn("line-clamp-3 break-words", !isUnread && "font-normal")}>
          {t(key, { actor: actor ?? t("someone"), subject })}
        </span>
        <time
          dateTime={createdAt}
          title={createdText}
          className="text-muted-foreground text-xs font-normal"
          suppressHydrationWarning
        >
          {/* The server's clock may run ahead; a past event never shows as in the future. */}
          {created
            ? format.relativeTime(new Date(Math.min(created.getTime(), now.getTime())), now)
            : createdText}
        </time>
      </span>
      {isUnread && (
        <span
          aria-hidden
          className={cn(OPS_GRID_ACCENT, "mt-1.5 size-2 shrink-0 rounded-full bg-current")}
        />
      )}
    </>
  );

  if (url === null) {
    return (
      <li className={OPS_GRID_HAIRLINE}>
        {isUnread ? (
          <button
            type="button"
            className={cn(ROW, OPS_GRID_HIGHLIGHT, "cursor-pointer")}
            onClick={() => onMarkRead(id)}
          >
            {content}
          </button>
        ) : (
          <div className={ROW}>{content}</div>
        )}
      </li>
    );
  }

  const handleClick = (event: MouseEvent) => {
    // With a modifier key the browser opens the link elsewhere or saves it.
    if (event.metaKey || event.ctrlKey || event.shiftKey || event.altKey) {
      onMarkRead(id);
      return;
    }
    event.preventDefault();
    onOpen(id, url);
  };
  const handleAuxClick = (event: MouseEvent) => {
    if (event.button === MIDDLE_BUTTON) {
      onMarkRead(id);
    }
  };

  return (
    <li className={OPS_GRID_HAIRLINE}>
      <a
        href={url}
        className={cn(ROW, OPS_GRID_HIGHLIGHT)}
        onClick={isUnread ? handleClick : undefined}
        onAuxClick={isUnread ? handleAuxClick : undefined}
      >
        {content}
      </a>
    </li>
  );
}
