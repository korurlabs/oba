import { createLoader, parseAsBoolean, parseAsInteger } from "nuqs/server";
import type { Values } from "nuqs";
import type { InboxListFilters } from "@oba/shared/features/inbox";

export const INBOX_PAGE_SIZE = 25;

/** The server cannot read an offset above a 32 bit integer; no inbox comes near this page. */
const MAX_PAGE = 1_000_000;

/**
 * The notification list's unread filter and page in the URL, so a filtered
 * list can be reloaded and shared. Server-safe: the page parses the same
 * parsers to prefetch under the key the client builds.
 */
export const inboxFilterParams = {
  unread: parseAsBoolean.withDefault(false),
  page: parseAsInteger.withDefault(1),
};

export type InboxFilterParams = Values<typeof inboxFilterParams>;

export const loadInboxFilterParams = createLoader(inboxFilterParams);

/**
 * The query the list sends for its URL state. `unread` is left out when the
 * list shows everything, because the server reads `false` as "read ones only".
 */
export function toInboxQuery({ unread, page }: InboxFilterParams): InboxListFilters {
  const query: InboxListFilters = {
    page: Math.min(Math.max(1, page), MAX_PAGE),
    amount: INBOX_PAGE_SIZE,
  };
  if (unread) query.unread = true;
  return query;
}
