import { inboxUnreadCountSchema } from "@oba/shared/features/inbox";
import { z } from "zod";

// ── Realtime Schemas ────────────────────────────────────────────────

/** The signal on the reader's inbox queue: their unread count after a change. */
export const inboxUnreadChangedSignalSchema = inboxUnreadCountSchema.extend({
  type: z.literal("INBOX_UNREAD_CHANGED"),
});

// ── Types ───────────────────────────────────────────────────────────

export type InboxUnreadChangedSignal = z.infer<typeof inboxUnreadChangedSignalSchema>;
