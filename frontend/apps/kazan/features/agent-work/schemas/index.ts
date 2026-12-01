import { z } from "zod";
import { AGENT_ACTION_REFUSED_CODE } from "@/lib/agent-member";

// ── Limits (mirror the agent work requests on the server) ───────────

/** Longest decision comment the server accepts. */
export const PLAN_DECISION_COMMENT_MAX = 10000;
/** Most review comments one "send review" request may name. */
export const REVIEW_COMMENT_SELECTION_MAX = 100;
/** PLAN runs a ticket may start in {@link PLAN_RUN_CAP_WINDOW_HOURS} hours. */
export const PLAN_RUN_CAP = 3;
export const PLAN_RUN_CAP_WINDOW_HOURS = 24;

// ── Error codes the panel reacts to ─────────────────────────────────

export const AGENT_WORK_ERROR_CODES = {
  /** An agent called; only a person starts, retries, cancels, decides or sends a review (403). */
  agentRefused: AGENT_ACTION_REFUSED_CODE,
  /** The caller lacks the role the action needs, such as an approver's organization role (403). */
  roleRefused: "GEN_SEC_003",
  /** The plan run cap or the retry rate is reached (429). */
  tooManyRequests: "GEN_API_004",
  /** The ticket has a queued or running agent run (409). */
  runOpen: "KAZ_STA_021",
  /** The run already ended, so it cannot be cancelled (409). */
  runNotRunning: "KAZ_STA_024",
  /** No failed, timed-out or cancelled run to retry, or the ticket is done (409). */
  nothingToRetry: "KAZ_STA_028",
  /** No run is held on the pull request, possibly released by someone else (409). */
  notHeld: "KAZ_STA_035",
  /** The agent has no active owner or no routine; a held run stays held (409). */
  notFireable: "KAZ_STA_036",
  /** The pull request moved to a head that changes agent configuration again (409). */
  heldAgain: "KAZ_STA_037",
  /** The run's agent is no longer assigned or can no longer start (422). */
  agentNotStartable: "KAZ_VAL_066",
  /** The run does not exist on this ticket (404). */
  runNotFound: "KAZ_NOT_022",
} as const;

// ── Enum Schemas ────────────────────────────────────────────────────

export const AgentRunKindSchema = z.enum(["PLAN", "BUILD", "FIX", "CI_FIX"]);
export type AgentRunKind = z.infer<typeof AgentRunKindSchema>;
export const AgentRunKind = AgentRunKindSchema.enum;

export const AgentRunStateSchema = z.enum(["QUEUED", "RUNNING", "SUCCEEDED", "FAILED", "TIMED_OUT", "CANCELLED"]);
export type AgentRunState = z.infer<typeof AgentRunStateSchema>;
export const AgentRunState = AgentRunStateSchema.enum;

export const AgentPlanStateSchema = z.enum(["PROPOSED", "APPROVED", "REJECTED", "SUPERSEDED"]);
export type AgentPlanState = z.infer<typeof AgentPlanStateSchema>;
export const AgentPlanState = AgentPlanStateSchema.enum;

export const AgentPlanDecisionSchema = z.enum(["APPROVE", "REJECT"]);
export type AgentPlanDecision = z.infer<typeof AgentPlanDecisionSchema>;
export const AgentPlanDecision = AgentPlanDecisionSchema.enum;

export const AgentPullRequestStateSchema = z.enum(["OPEN", "MERGED", "CLOSED"]);
export type AgentPullRequestState = z.infer<typeof AgentPullRequestStateSchema>;

export const AgentPullRequestCiStateSchema = z.enum(["PENDING", "GREEN", "RED", "NONE"]);
export type AgentPullRequestCiState = z.infer<typeof AgentPullRequestCiStateSchema>;

// ── Request Schemas ─────────────────────────────────────────────────

/** A decision on one plan version; the server refuses any version but the newest PROPOSED one. */
export const agentPlanDecisionRequestSchema = z.object({
  versionNumber: z.number().int().positive(),
  decision: AgentPlanDecisionSchema,
  comment: z.string().max(PLAN_DECISION_COMMENT_MAX).optional(),
});

/** Starts a PLAN run of one assigned agent on a ticket in TODO. */
export const agentRunStartRequestSchema = z.object({
  agentUserId: z.string(),
});

/** The counting review comments the reader chose for the agent's next FIX run. */
export const agentReviewSendRequestSchema = z.object({
  commentIds: z.array(z.number().int()).min(1).max(REVIEW_COMMENT_SELECTION_MAX),
});

// ── Response Schemas ────────────────────────────────────────────────

/** One agent run as the panel shows it. */
export const agentRunResponseSchema = z.object({
  id: z.string(),
  ticketId: z.string(),
  agentUserId: z.string(),
  kind: AgentRunKindSchema,
  state: AgentRunStateSchema,
  /** The plan version a BUILD run implements; null for other kinds. */
  planId: z.string().nullable(),
  /** The agent session, once the routine reported it. */
  sessionUrl: z.string().nullable(),
  /** Why the run failed, as the agent or the server wrote it. */
  failureReason: z.string().nullable(),
  createdAt: z.string(),
  startedAt: z.string().nullable(),
  deadlineAt: z.string().nullable(),
  finishedAt: z.string().nullable(),
});

/** The new state of a decided plan version. */
export const agentPlanVersionResponseSchema = z.object({
  id: z.string(),
  versionNumber: z.number(),
  sha256: z.string(),
  state: AgentPlanStateSchema,
});

/** One version of the plan an agent proposed for the ticket. */
export const agentPlanResponseSchema = agentPlanVersionResponseSchema.extend({
  repositoryFullName: z.string(),
  /** The plan as the agent wrote it; shown as plain text. */
  content: z.string(),
  /** The paths the agent said it would change. */
  fileScope: z.array(z.string()),
  createdAt: z.string(),
  decidedByFirstName: z.string().nullable().optional(),
  decidedByLastName: z.string().nullable().optional(),
  decidedAt: z.string().nullable().optional(),
  decisionComment: z.string().nullable().optional(),
  /** True when the ticket's title or description changed after the plan run read them. */
  ticketChanged: z.boolean().optional(),
  /** The title the plan run read. */
  servedTitle: z.string().nullable().optional(),
  /** The description the plan run read. */
  servedDescription: z.string().nullable().optional(),
});

/** The pull request the ticket's agent opened, with its CI and fix loop state. */
export const agentPullRequestResponseSchema = z.object({
  repositoryFullName: z.string(),
  number: z.number(),
  url: z.string(),
  headBranch: z.string(),
  headSha: z.string(),
  authorLogin: z.string(),
  state: AgentPullRequestStateSchema,
  ciState: AgentPullRequestCiStateSchema,
  ciRoundsUsed: z.number(),
  fixRunsUsed: z.number(),
  /** A review was sent while a run was open; the FIX run follows when it ends. */
  fixPending: z.boolean(),
  /**
   * The kind of the fix run held because the head changes agent
   * configuration; null when nothing is held. A person releases it by Retry.
   */
  heldRunKind: AgentRunKindSchema.nullable(),
  /** The agent configuration paths that held the run. */
  heldPaths: z.array(z.string()).nullable(),
  /** The head commit the hold is bound to. */
  heldHeadSha: z.string().nullable(),
});

/** A pull request review comment that counts toward the next FIX run. */
export const agentReviewCommentResponseSchema = z.object({
  id: z.number(),
  url: z.string(),
  authorLogin: z.string(),
  path: z.string().nullable(),
  line: z.number().nullable(),
  body: z.string(),
  /** The author may be an agent: its login belongs to an agent or the agent's owner. */
  agentPossible: z.boolean(),
});

/** Everything the agent panel of one ticket shows. */
export const agentWorkResponseSchema = z.object({
  runs: z.array(agentRunResponseSchema),
  plans: z.array(agentPlanResponseSchema),
  pullRequest: agentPullRequestResponseSchema.nullable(),
  reviewComments: z.array(agentReviewCommentResponseSchema),
  /** True when the reader is an approver: a person with the organization role ADMIN or OWNER. */
  callerCanDecide: z.boolean(),
  /** True when GitHub could not be read, so the review comments may be missing. */
  reviewCommentsUnavailable: z.boolean().optional(),
});

// ── Form Schema ─────────────────────────────────────────────────────
// The messages are i18n keys under `agentWork`.

/** A rejection explains itself so the agent can write the next version; an approval may add a note. */
export const agentPlanDecisionFormSchema = z
  .object({
    decision: AgentPlanDecisionSchema,
    comment: z.string().trim().max(PLAN_DECISION_COMMENT_MAX, "decision.commentTooLong"),
  })
  .refine((values) => values.decision !== AgentPlanDecision.REJECT || values.comment.length > 0, {
    message: "decision.commentRequired",
    path: ["comment"],
  });

// ── Inferred Types ──────────────────────────────────────────────────

export type AgentPlanDecisionRequest = z.infer<typeof agentPlanDecisionRequestSchema>;
export type AgentRunStartRequest = z.infer<typeof agentRunStartRequestSchema>;
export type AgentReviewSendRequest = z.infer<typeof agentReviewSendRequestSchema>;
export type AgentRunResponse = z.infer<typeof agentRunResponseSchema>;
export type AgentPlanVersionResponse = z.infer<typeof agentPlanVersionResponseSchema>;
export type AgentPlanResponse = z.infer<typeof agentPlanResponseSchema>;
export type AgentPullRequestResponse = z.infer<typeof agentPullRequestResponseSchema>;
export type AgentReviewCommentResponse = z.infer<typeof agentReviewCommentResponseSchema>;
export type AgentWorkResponse = z.infer<typeof agentWorkResponseSchema>;
export type AgentPlanDecisionFormValues = z.infer<typeof agentPlanDecisionFormSchema>;
