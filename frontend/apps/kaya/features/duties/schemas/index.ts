import { z } from "zod";

/** ACTIVE starts runs, PAUSED was halted by Kaya, STOPPED was never started or a person stopped it. */
export const DutyStatusSchema = z.enum(["ACTIVE", "PAUSED", "STOPPED"]);
export type DutyStatus = z.infer<typeof DutyStatusSchema>;
export const DutyStatus = DutyStatusSchema.enum;

/** `GET /duties`: 1-based page, newest first; the server refuses more than 50 rows. */
export const dutyQueryRequestSchema = z.object({
  page: z.number().int().min(1).optional(),
  amount: z.number().int().min(1).max(50).optional(),
});

/** The version the person read: whoever starts a duty approves its goal, so a changed duty must not start. */
export const dutyStartRequestSchema = z.object({ version: z.number().int() });

/** A user or repository; `name` is null when the organization has no such user or repository. */
export const dutyReferenceResponseSchema = z.object({
  id: z.string(),
  name: z.string().nullable(),
});

export const dutyListResponseSchema = z.object({
  id: z.string(),
  name: z.string(),
  status: DutyStatusSchema,
  agent: dutyReferenceResponseSchema,
  /** The person who is told when the duty needs attention. */
  namedUser: dutyReferenceResponseSchema,
  repository: dutyReferenceResponseSchema,
  workflowName: z.string(),
  maxRunsPerDay: z.number().int(),
  maxTicketStartsPerWeek: z.number().int(),
  /** Time of day in UTC as `HH:mm`, not an instant. */
  startTime: z.string(),
});

export const dutyDetailResponseSchema = dutyListResponseSchema.extend({
  /** Written by a person, so untrusted plain text. */
  goal: z.string(),
  version: z.number().int(),
});

export type DutyQueryRequest = z.infer<typeof dutyQueryRequestSchema>;
export type DutyStartRequest = z.infer<typeof dutyStartRequestSchema>;
export type DutyListResponse = z.infer<typeof dutyListResponseSchema>;
export type DutyDetailResponse = z.infer<typeof dutyDetailResponseSchema>;
