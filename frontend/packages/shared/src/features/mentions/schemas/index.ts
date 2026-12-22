import { z } from "zod";

import { instantSchema } from "../../../lib/date-schemas";

// ── Enum Schemas ───────────────────────────────────────────────────

/** The kinds of item this client can ask for. */
export const MentionEntityTypeSchema = z.enum([
  "USER",
  "TICKET",
  "COMPLIANCE_POLICY",
  "RELATION",
  "DOCUMENT",
  "KALKAN_PAGE",
]);
export type MentionEntityType = z.infer<typeof MentionEntityTypeSchema>;
export const MentionEntityType = MentionEntityTypeSchema.enum;

// ── Request Schemas ─────────────────────────────────────────────────

/** The search texts the server accepts; it refuses any other text with a 422. */
export const mentionSearchSchema = z
  .string()
  .trim()
  .min(2)
  .max(100)
  .regex(/^\P{Cc}*$/u);

/** Ids are checked with `z.guid()`: seeded rows carry no RFC 9562 version. */
export const mentionKeySchema = z.object({
  type: MentionEntityTypeSchema,
  id: z.guid(),
});

/**
 * `search` is any string, because it also holds text that is still being typed.
 * `mentionSearchSchema` decides whether that text can be sent.
 */
export const mentionTargetParamsSchema = z.object({
  search: z.string(),
  types: z.array(MentionEntityTypeSchema).optional(),
  amount: z.number().int().min(1).max(20).optional(),
});

// ── Response Schemas ────────────────────────────────────────────────

/**
 * `type` and `app` are read as plain strings, so that a value this client does
 * not know yet cannot fail the parse of the whole list. A member belongs to no
 * app and has no page, so `app` is null and `path` is empty.
 */
export const mentionTargetSchema = z.object({
  type: z.string(),
  id: z.guid(),
  label: z.string(),
  app: z.string().nullable(),
  path: z.string(),
});

export const mentionSourceSchema = z.object({
  source: mentionTargetSchema,
  mentionedAt: instantSchema,
});

// ── Types ───────────────────────────────────────────────────────────

export type MentionKey = z.infer<typeof mentionKeySchema>;
export type MentionTargetParams = z.infer<typeof mentionTargetParamsSchema>;
export type MentionTarget = z.infer<typeof mentionTargetSchema>;
export type MentionSource = z.infer<typeof mentionSourceSchema>;
