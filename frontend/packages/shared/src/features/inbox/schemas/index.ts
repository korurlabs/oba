import { z } from "zod";

import { instantSchema } from "../../../lib/date-schemas";
import type { GrantedApp } from "../../users/schema";

// ── Enum Schemas ───────────────────────────────────────────────────

/** The notification kinds this client has its own text for. */
export const InboxNotificationKindSchema = z.enum([
  "TICKET_ASSIGNED",
  "CHAT_MENTION",
  "REVIEW_REQUESTED",
  "MENTIONED",
]);
export type InboxNotificationKind = z.infer<typeof InboxNotificationKindSchema>;
export const InboxNotificationKind = InboxNotificationKindSchema.enum;

// ── Response Schemas ────────────────────────────────────────────────

/** Ids are checked with `z.guid()`: seeded rows carry no RFC 9562 version. */
export const inboxActorSchema = z.object({
  id: z.guid(),
  displayName: z.string().nullable(),
});

/**
 * `app` and `kind` are read as plain strings, so that a value this client does
 * not know yet cannot fail the parse of the whole list.
 */
export const inboxNotificationSchema = z.object({
  id: z.guid(),
  app: z.string(),
  kind: z.string(),
  subject: z.string(),
  path: z.string(),
  actor: inboxActorSchema.nullable(),
  createdAt: instantSchema,
  readAt: instantSchema.nullable(),
});

export const inboxUnreadCountSchema = z.object({
  unreadCount: z.number().int().nonnegative(),
});

// ── Types ───────────────────────────────────────────────────────────

export type InboxActor = z.infer<typeof inboxActorSchema>;
export type InboxNotification = z.infer<typeof inboxNotificationSchema>;
export type InboxUnreadCount = z.infer<typeof inboxUnreadCountSchema>;

/** Query parameters of the list; `page` is 1-based and `amount` at most 50. */
export interface InboxListFilters {
  page?: number;
  amount?: number;
  unread?: boolean;
  app?: GrantedApp;
}
