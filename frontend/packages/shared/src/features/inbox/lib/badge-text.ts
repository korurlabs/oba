/** Counts above this show as "99+". */
const MAX_SHOWN_COUNT = 99;

/** The unread count as a badge shows it, or null when there is nothing to show. */
export function inboxBadgeText(unreadCount: number): string | null {
  if (unreadCount <= 0) {
    return null;
  }
  return unreadCount > MAX_SHOWN_COUNT ? `${MAX_SHOWN_COUNT}+` : String(unreadCount);
}
