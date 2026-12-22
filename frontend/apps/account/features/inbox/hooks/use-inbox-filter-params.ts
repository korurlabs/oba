"use client";

import { useQueryStates } from "nuqs";
import { inboxFilterParams } from "../lib/inbox-filters";

/** The notification list's unread filter and page, synced with the URL. */
export function useInboxFilterParams() {
  return useQueryStates(inboxFilterParams);
}
