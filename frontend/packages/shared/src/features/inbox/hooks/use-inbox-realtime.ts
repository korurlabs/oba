"use client";

import { useQueryClient } from "@tanstack/react-query";

import { inboxUnreadChangedSignalSchema, type InboxUnreadCount } from "../schemas";
import { INBOX_KEYS } from "./query-keys";

/** The reader's own inbox signals: the unread count after every change of it. */
const INBOX_USER_DESTINATION = "/user/queue/inbox";

export interface InboxRealtime {
  /** The queue to subscribe to, or null while the connection serves no organization. */
  destination: string | null;
  /** Takes the parsed body of every frame of `destination`. */
  onSignal: (body: unknown) => void;
  /** Runs after every point where signals may have been missed. */
  onResync: () => void;
}

/**
 * What an app with a realtime connection does to keep the unread count of the
 * inbox bell live. The app subscribes, because the connection is its own.
 *
 * The signal names no organization. Its count belongs to the organization the
 * realtime connection serves, so it is stored under that one. The connection
 * serves none while the app is closed in the selected organization; the bell
 * then relies on its own polling.
 */
export function useInboxRealtime(organizationId: string | null): InboxRealtime {
  const queryClient = useQueryClient();

  return {
    destination: organizationId ? INBOX_USER_DESTINATION : null,
    onSignal: (body) => {
      if (!organizationId) return;
      const parsed = inboxUnreadChangedSignalSchema.safeParse(body);
      if (!parsed.success) {
        // Not refetched: an unreadable signal does not show that the count
        // changed, and if every signal were unreadable, each would cost a request
        // in every open tab. The bell reads the count every minute and on focus,
        // so a missed change shows up soon. The body and the parse error stay out
        // of the log, because nothing is known about what an unreadable body holds.
        console.error("[InboxRealtimeSync] unreadable signal; ignored");
        return;
      }
      const { unreadCount } = parsed.data;
      queryClient.setQueryData<InboxUnreadCount>(INBOX_KEYS.unreadCount(organizationId), {
        unreadCount,
      });
    },
    onResync: () => {
      if (!organizationId) return;
      void queryClient.invalidateQueries({ queryKey: INBOX_KEYS.unreadCount(organizationId) });
    },
  };
}
