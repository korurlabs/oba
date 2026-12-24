"use client";

import { INBOX_KEYS, type InboxUnreadCount } from "@oba/shared/features/inbox";
import { useQueryClient } from "@tanstack/react-query";

import { useRealtimeResync } from "@/features/realtime/hooks/use-realtime-resync";
import { useRealtimeSubscription } from "@/features/realtime/hooks/use-realtime-subscription";
import { useRealtimeContext } from "@/features/realtime/realtime-provider";
import { inboxUnreadChangedSignalSchema } from "../schemas";

/** The reader's own inbox signals: the unread count after every change of it. */
const INBOX_USER_DESTINATION = "/user/queue/inbox";

/**
 * Keeps the unread count of the inbox bell live. It draws nothing.
 *
 * The signal names no organization. Its count belongs to the organization the
 * realtime connection serves, so it is stored under that one. The connection
 * serves none while Kazan is closed in the selected organization; the bell then
 * relies on its own polling.
 */
export function InboxRealtimeSync() {
  const queryClient = useQueryClient();
  const { organizationId } = useRealtimeContext();

  useRealtimeSubscription(organizationId ? INBOX_USER_DESTINATION : null, (body: unknown) => {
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
  });

  useRealtimeResync(() => {
    if (!organizationId) return;
    void queryClient.invalidateQueries({ queryKey: INBOX_KEYS.unreadCount(organizationId) });
  });

  return null;
}
