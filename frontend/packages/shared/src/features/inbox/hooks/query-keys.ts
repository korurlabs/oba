import type { InboxListFilters } from "../schemas";

/**
 * Query keys of the inbox. Every key names the organization, so that a switch
 * never shows the notifications of the previous one. This file stays free of
 * "use client", so that a server component can prefetch under the same keys.
 */
export const INBOX_KEYS = {
  all: ["inbox"] as const,
  list: (organizationId: string, filters: InboxListFilters) =>
    [...INBOX_KEYS.all, "list", organizationId, filters] as const,
  unreadCount: (organizationId: string) =>
    [...INBOX_KEYS.all, "unread-count", organizationId] as const,
};
