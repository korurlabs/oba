import { z } from "zod";

// ── Enum Schemas ───────────────────────────────────────────────────
/**
 * Where a lesson stands. Sessions get only APPROVED lessons; a lesson an agent
 * or a member below ADMIN records waits as PROPOSED until a person decides.
 */
export const LessonStatusSchema = z.enum(["PROPOSED", "APPROVED", "REJECTED", "RETIRED"]);
export type LessonStatus = z.infer<typeof LessonStatusSchema>;
export const LessonStatus = LessonStatusSchema.enum;

/** A person's decision on a lesson: APPROVE a proposed or approved one, REJECT a proposed one, RETIRE an approved one. */
export const LessonDecisionSchema = z.enum(["APPROVE", "REJECT", "RETIRE"]);
export type LessonDecision = z.infer<typeof LessonDecisionSchema>;
export const LessonDecision = LessonDecisionSchema.enum;

/** PROPOSAL backs the lesson when it was recorded; RECURRENCE is a later case of the same mistake. */
export const LessonEvidenceKindSchema = z.enum(["PROPOSAL", "RECURRENCE"]);
export type LessonEvidenceKind = z.infer<typeof LessonEvidenceKindSchema>;
export const LessonEvidenceKind = LessonEvidenceKindSchema.enum;

/** What showed the mistake that the evidence points to. */
export const LessonEvidenceSourceSchema = z.enum([
  "PLAN_CHANGES_REQUESTED",
  "PR_REVIEW",
  "CI_FAILURE",
  "HUMAN_CORRECTION",
]);
export type LessonEvidenceSource = z.infer<typeof LessonEvidenceSourceSchema>;
export const LessonEvidenceSource = LessonEvidenceSourceSchema.enum;

// ── Limits ─────────────────────────────────────────────────────────
// The limits equal the server's; the server stays the authority.
export const LESSON_LIMITS = {
  pageSizeMax: 100,
  searchMax: 200,
  titleMax: 300,
  bodyMax: 4000,
  reasonMax: 500,
} as const;

// ── Request Schemas ─────────────────────────────────────────────────
/**
 * `GET /lessons`: 1-based page, newest first. `organizationWide` true keeps
 * only the lessons of no repository; `sessionId` is a Claude Code session id,
 * and one Kaya has not seen yet matches nothing rather than failing.
 */
export const lessonQueryRequestSchema = z.object({
  page: z.number().int().min(1).optional(),
  amount: z.number().int().min(1).max(LESSON_LIMITS.pageSizeMax).optional(),
  repositoryId: z.string().optional(),
  organizationWide: z.boolean().optional(),
  userId: z.string().optional(),
  sessionId: z.string().optional(),
  search: z.string().max(LESSON_LIMITS.searchMax).optional(),
  status: LessonStatusSchema.optional(),
});

/**
 * A lesson as a member writes it. An update replaces every field, so the
 * repository is always stated: null applies the lesson to the whole organization.
 */
export const lessonRequestSchema = z.object({
  title: z
    .string()
    .trim()
    .min(1, "Enter a title.")
    .max(LESSON_LIMITS.titleMax, `A title has at most ${LESSON_LIMITS.titleMax} characters.`),
  body: z
    .string()
    .trim()
    .min(1, "Enter the text.")
    .max(LESSON_LIMITS.bodyMax, `The text has at most ${LESSON_LIMITS.bodyMax} characters.`),
  repositoryId: z.string().nullable(),
});

/** `POST /lessons/{lessonId}/decision`: REJECT and RETIRE need the decider's reason. */
export const lessonDecisionRequestSchema = z
  .object({
    decision: LessonDecisionSchema,
    reason: z
      .string()
      .trim()
      .max(LESSON_LIMITS.reasonMax, `A reason has at most ${LESSON_LIMITS.reasonMax} characters.`)
      .transform((reason) => (reason === "" ? undefined : reason))
      .optional(),
  })
  .superRefine((request, context) => {
    if (request.decision !== "APPROVE" && request.reason === undefined) {
      context.addIssue({
        code: "custom",
        path: ["reason"],
        message:
          request.decision === "REJECT"
            ? "Say why the lesson is rejected."
            : "Say why the lesson is retired.",
      });
    }
  });

// ── Response Schemas ────────────────────────────────────────────────
/** A repository or user; `name` is null for a user who left the organization. */
export const lessonReferenceResponseSchema = z.object({
  id: z.string(),
  name: z.string().nullish(),
});

export const lessonSessionResponseSchema = z.object({
  /** Row id of the session. */
  id: z.string(),
  /** Claude Code session id, the id of the session page. */
  sessionId: z.string(),
  title: z.string().nullish(),
});

export const lessonListResponseSchema = z.object({
  id: z.string(),
  /** The rule as a sentence. */
  title: z.string(),
  /** Markdown written by members and agents, so it is untrusted. */
  body: z.string(),
  /** Null for a lesson of the whole organization. */
  repository: lessonReferenceResponseSchema.nullish(),
  /** The author. */
  user: lessonReferenceResponseSchema,
  /** The Claude Code session that recorded it; Kaya may not know that session. */
  claudeSessionId: z.string().nullish(),
  /** Null when no session recorded the lesson or Kaya does not know it, so no link can show. */
  session: lessonSessionResponseSchema.nullish(),
  createdAt: z.string(),
  updatedAt: z.string(),
  /** The caller is the author, an ADMIN or an OWNER. */
  canEdit: z.boolean(),
  status: LessonStatusSchema,
  /** Who made the last decision; null while nobody has decided. */
  decidedBy: lessonReferenceResponseSchema.nullish(),
  decidedAt: z.string().nullish(),
  decisionReason: z.string().nullish(),
  /** The cases of the same mistake recorded since the last decision, or since its creation when nobody decided. */
  recurrences: z.number().int(),
  /** The caller may make at least one decision on it now: an ADMIN or OWNER who did not write it, nor owns the agent that did. */
  canDecide: z.boolean(),
});

/** The values the list's selects offer: only those the organization's lessons hold. */
export const lessonFiltersResponseSchema = z.object({
  repositories: z.array(lessonReferenceResponseSchema),
  users: z.array(lessonReferenceResponseSchema),
});

/** A link and an excerpt that back a lesson, written by agents and members, so untrusted plain text. */
export const lessonEvidenceResponseSchema = z.object({
  id: z.string(),
  kind: LessonEvidenceKindSchema,
  source: LessonEvidenceSourceSchema,
  url: z.string(),
  excerpt: z.string(),
  /** Who recorded it. */
  user: lessonReferenceResponseSchema,
  claudeSessionId: z.string().nullish(),
  createdAt: z.string(),
});

export const lessonDetailResponseSchema = lessonListResponseSchema.extend({
  /** Newest first. */
  evidence: z.array(lessonEvidenceResponseSchema),
});

// ── Inferred Types ──────────────────────────────────────────────────
export type LessonQueryRequest = z.infer<typeof lessonQueryRequestSchema>;
export type LessonRequest = z.output<typeof lessonRequestSchema>;
export type LessonDecisionRequest = z.output<typeof lessonDecisionRequestSchema>;
export type LessonReferenceResponse = z.infer<typeof lessonReferenceResponseSchema>;
export type LessonListResponse = z.infer<typeof lessonListResponseSchema>;
export type LessonFiltersResponse = z.infer<typeof lessonFiltersResponseSchema>;
export type LessonSessionResponse = z.infer<typeof lessonSessionResponseSchema>;
export type LessonEvidenceResponse = z.infer<typeof lessonEvidenceResponseSchema>;
export type LessonDetailResponse = z.infer<typeof lessonDetailResponseSchema>;
