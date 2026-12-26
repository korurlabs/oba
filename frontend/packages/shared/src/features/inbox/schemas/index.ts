import { z } from "zod";

import { instantSchema } from "../../../lib/date-schemas";
import { grantedAppSchema } from "../../users/schema";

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

// ── Request Schemas ─────────────────────────────────────────────────

export const inboxListParamsSchema = z.object({
  page: z.number().int().min(1).optional(),
  amount: z.number().int().min(1).max(50).optional(),
  unread: z.boolean().optional(),
  app: grantedAppSchema.optional(),
});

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

// ── Realtime Schemas ────────────────────────────────────────────────

/** The signal on the reader's inbox queue: their unread count after a change. */
export const inboxUnreadChangedSignalSchema = inboxUnreadCountSchema.extend({
  type: z.literal("INBOX_UNREAD_CHANGED"),
});

// ── Types ───────────────────────────────────────────────────────────

export type InboxListFilters = z.infer<typeof inboxListParamsSchema>;
export type InboxActor = z.infer<typeof inboxActorSchema>;
export type InboxNotification = z.infer<typeof inboxNotificationSchema>;
export type InboxUnreadCount = z.infer<typeof inboxUnreadCountSchema>;
