export * from "./schemas";
export {
  useInboxNotifications,
  useInboxUnreadCount,
  useMarkAllInboxRead,
  useMarkInboxRead,
} from "./hooks/use-inbox";
export { INBOX_KEYS } from "./hooks/query-keys";
export { INBOX_ROUTES } from "./constants/api-routes";
export { listInboxNotifications } from "./api";
export { InboxBell, type InboxBellProps } from "./components/inbox-bell";

// ── Library helpers (pure, no React) ─────────────────────────────────
export { appPathUrl } from "./lib/app-path-url";
export { inboxBadgeText } from "./lib/badge-text";
