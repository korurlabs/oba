"use client";

import { InboxBell, useInboxRealtime } from "@oba/shared/features/inbox";
import { useOrganizationId } from "@oba/shared/features/organizations/hooks/use-organization-id";

import { useRealtimeResync } from "@/features/realtime/hooks/use-realtime-resync";
import { useRealtimeSubscription } from "@/features/realtime/hooks/use-realtime-subscription";
import { useRealtimeContext } from "@/features/realtime/realtime-provider";

/**
 * The notification bell of the organization in use, its unread count kept live
 * by Chat's realtime connection. The bell takes the selected organization and
 * not the connection's, because the connection serves none where Chat is
 * closed, while the member still has notifications of other apps there.
 */
export function LiveInboxBell() {
  const { organizationId: connectedOrganizationId } = useRealtimeContext();
  const { destination, onSignal, onResync } = useInboxRealtime(connectedOrganizationId);

  useRealtimeSubscription(destination, onSignal);
  useRealtimeResync(onResync);

  return <InboxBell organizationId={useOrganizationId()} />;
}
