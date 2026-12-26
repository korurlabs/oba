export * from "./schemas";
export {
  useInboxNotifications,
  useInboxUnreadCount,
  useMarkAllInboxRead,
  useMarkInboxRead,
} from "./hooks/use-inbox";
export { useInboxRealtime, type InboxRealtime } from "./hooks/use-inbox-realtime";
export { useLogInboxFailure } from "./hooks/use-log-inbox-failure";
export { useOpenNotification } from "./hooks/use-open-notification";
export { INBOX_KEYS } from "./hooks/query-keys";
export { INBOX_ROUTES } from "./constants/api-routes";
export { listInboxNotifications } from "./api";
export { InboxBell, type InboxBellProps } from "./components/inbox-bell";
export { InboxItem, type InboxItemProps } from "./components/inbox-item";

// ── Library helpers (pure, no React) ─────────────────────────────────
export { appPathUrl } from "./lib/app-path-url";
export { inboxBadgeText } from "./lib/badge-text";
