"use client";

import { useInboxRealtime } from "@oba/shared/features/inbox";

import { useRealtimeResync } from "@/features/realtime/hooks/use-realtime-resync";
import { useRealtimeSubscription } from "@/features/realtime/hooks/use-realtime-subscription";
import { useRealtimeContext } from "@/features/realtime/realtime-provider";

/** Keeps the unread count of the inbox bell live. It draws nothing. */
export function InboxRealtimeSync() {
  const { organizationId } = useRealtimeContext();
  const { destination, onSignal, onResync } = useInboxRealtime(organizationId);

  useRealtimeSubscription(destination, onSignal);
  useRealtimeResync(onResync);

  return null;
}
