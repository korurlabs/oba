import type { QueryClient } from "@tanstack/react-query";
import {
  INBOX_KEYS,
  listInboxNotifications,
  type InboxListFilters,
} from "@oba/shared/features/inbox";

/**
 * Server-side prefetch of one page of the member's notifications, under the
 * key and with the api function `useInboxNotifications` uses, so the list
 * renders with its rows in the first HTML payload.
 *
 * Best-effort: only an answer with data is cached; otherwise the cache stays
 * empty and the hook fetches on mount. The log names only the error's name and
 * message, never the error object, because the cause of an `ApiError` carries
 * the request with its bearer token.
 */
export async function prefetchInboxNotifications(
  queryClient: QueryClient,
  organizationId: string,
  query: InboxListFilters
): Promise<void> {
  try {
    const response = await listInboxNotifications(organizationId, query);
    if (response.data) {
      // The whole answer, as the hook caches it: the page also reads `pagination`.
      queryClient.setQueryData(INBOX_KEYS.list(organizationId, query), response);
      return;
    }
    console.error("[notifications-page] prefetch failed, client will refetch:", response.message);
  } catch (error) {
    const reason = error instanceof Error ? `${error.name}: ${error.message}` : String(error);
    console.error("[notifications-page] prefetch failed, client will refetch:", reason);
  }
}
