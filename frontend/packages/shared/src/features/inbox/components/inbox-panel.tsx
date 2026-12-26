"use client";

import { useNow, useTranslations } from "next-intl";
import { useEffect, useRef } from "react";
import { Button } from "@oba/ui/components/button";
import { MENU_HEADING } from "@oba/ui/components/menu-panel";
import { Skeleton } from "@oba/ui/components/skeleton";

import { isApiError } from "../../../api/axios";
import { ACCOUNT_LINKS } from "../../../constants/apps";
import { useInboxNotifications } from "../hooks/use-inbox";
import { useLogInboxFailure } from "../hooks/use-log-inbox-failure";
import { InboxItem, type InboxItemProps } from "./inbox-item";

/** The panel shows the newest notifications only; the Account page lists them all. */
const PANEL_FILTERS = { page: 1, amount: 10 };
/** How often the relative times are brought up to date. */
const TIME_REFRESH_MS = 60_000;
/** Stands for a successful answer that holds no list, which must not look like an empty inbox. */
const NO_DATA_ERROR = new Error("The notification list answer holds no data");

/** `aria-disabled` instead of `disabled`, which would drop the keyboard focus. */
const BUSY_BUTTON = "aria-disabled:cursor-not-allowed aria-disabled:opacity-50";

interface InboxPanelProps {
  organizationId: string;
  /** The id of the heading, which names the popover. */
  headingId: string;
  unreadCount: number | undefined;
  onOpen: InboxItemProps["onOpen"];
  onMarkRead: InboxItemProps["onMarkRead"];
  onMarkAllRead: () => void;
  isMarkingAll: boolean;
}

/** The content of the open popover. It mounts on every open, which refetches the list. */
export function InboxPanel({
  organizationId,
  headingId,
  unreadCount,
  onOpen,
  onMarkRead,
  onMarkAllRead,
  isMarkingAll,
}: InboxPanelProps) {
  const t = useTranslations("inbox");
  const now = useNow({ updateInterval: TIME_REFRESH_MS });
  const { data, error, isPending, isSuccess, isFetching, refetch } = useInboxNotifications(
    organizationId,
    PANEL_FILTERS,
    { refetchOnMount: "always" }
  );
  const failure = error ?? (isSuccess && !data.data ? NO_DATA_ERROR : null);
  useLogInboxFailure("[InboxPanel] loading the notifications failed:", failure, isSuccess);

  // A member who lost access must not keep reading the cached rows.
  const isRefused = isApiError(error) && (error.status === 401 || error.status === 403);
  const rows = (!isRefused && data?.data) || [];
  const canMarkAll = (unreadCount ?? 0) > 0 || rows.some((row) => !row.readAt);

  // The browser moves the focus to the page when the focused button disappears,
  // such as "Try again" after a success. It stays in the popover instead.
  const panelRef = useRef<HTMLDivElement>(null);
  useEffect(() => {
    if (document.activeElement === document.body) {
      panelRef.current?.focus();
    }
  });

  return (
    <div ref={panelRef} tabIndex={-1} className="outline-none">
      <div className="flex min-h-12 items-center justify-between gap-2 border-b px-1.5">
        <h2 id={headingId} className={MENU_HEADING}>
          {t("title")}
        </h2>
        {canMarkAll && (
          <Button
            variant="ghost"
            size="xs"
            className={BUSY_BUTTON}
            aria-disabled={isMarkingAll}
            onClick={() => {
              if (!isMarkingAll) onMarkAllRead();
            }}
          >
            {t("markAllRead")}
          </Button>
        )}
      </div>

      <div className="max-h-[min(24rem,60vh)] overflow-y-auto">
        {isPending && (
          <>
            <p role="status" className="sr-only">
              {t("loading")}
            </p>
            <div aria-hidden className="flex flex-col gap-3 px-3 py-2">
              {Array.from({ length: 3 }, (_, index) => (
                <Skeleton key={index} className="h-10 w-full" />
              ))}
            </div>
          </>
        )}
        {failure && (
          <div role="alert" className="flex flex-col items-center gap-2 p-4 text-center">
            <p className="text-destructive text-sm">{t("loadError")}</p>
            <Button
              variant="outline"
              size="sm"
              className={BUSY_BUTTON}
              aria-disabled={isFetching}
              onClick={() => {
                if (!isFetching) void refetch();
              }}
            >
              {t("retry")}
            </Button>
          </div>
        )}
        {!isPending && !failure && rows.length === 0 && (
          <p className="text-muted-foreground p-6 text-center text-sm">{t("empty")}</p>
        )}
        {rows.length > 0 && (
          <ul role="list" className="flex flex-col gap-0.5 p-1.5">
            {rows.map((row) => (
              <InboxItem
                key={row.id}
                notification={row}
                now={now}
                onOpen={onOpen}
                onMarkRead={onMarkRead}
              />
            ))}
          </ul>
        )}
      </div>

      <div className="flex justify-center border-t p-1">
        <Button variant="link" size="sm" asChild>
          <a href={ACCOUNT_LINKS.notifications}>{t("viewAll")}</a>
        </Button>
      </div>
    </div>
  );
}
