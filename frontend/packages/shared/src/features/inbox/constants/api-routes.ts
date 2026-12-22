/** Backend routes of the signed-in member's own inbox. */
export const INBOX_ROUTES = {
  list: "/inbox/notifications",
  unreadCount: "/inbox/notifications/unread-count",
  /** Takes the raw id and encodes it, so that it stays one path segment. */
  read: (id: string) => `/inbox/notifications/${encodeURIComponent(id)}/read`,
  readAll: "/inbox/notifications/read-all",
} as const;
