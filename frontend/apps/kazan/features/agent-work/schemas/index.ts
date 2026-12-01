import { z } from "zod";
import { AGENT_ACTION_REFUSED_CODE } from "@/lib/agent-member";

// ── Limits (mirror the agent work requests on the server) ───────────

/** Longest decision comment the server accepts. */
export const PLAN_DECISION_COMMENT_MAX = 10000;
/** Most review comments one "send review" request may name. */
export const REVIEW_COMMENT_SELECTION_MAX = 100;
/** A full commit SHA, the only form of a held head the server accepts in "send review". */
export const HELD_HEAD_SHA_PATTERN = /^[0-9a-fA-F]{40}$/;
/** PLAN runs a ticket may start in {@link PLAN_RUN_CAP_WINDOW_HOURS} hours. */
export const PLAN_RUN_CAP = 3;
export const PLAN_RUN_CAP_WINDOW_HOURS = 24;

// ── Error codes the panel reacts to ─────────────────────────────────

/**
 * The refusals of the agent work endpoints, keyed by the name of their words
 * under `agentWork.errors`. A code that is not listed shows the server's own
 * message.
 */
export const AGENT_WORK_ERROR_CODES = {
  /** An agent called; only a person starts, retries, cancels, decides or sends a review (403). */
  agentRefused: AGENT_ACTION_REFUSED_CODE,
  /**
   * The caller's organization role is too low (403): below MEMBER for a
   * write, or not ADMIN or OWNER for a plan decision.
   */
  organizationRoleRefused: "GEN_SEC_003",
  /** The caller's board role is below MEMBER (403). */
  boardRoleRefused: "KAZ_SEC_002",
  /** The caller, a person or an agent, is not a member of the board (404). */
  notBoardMember: "KAZ_NOT_002",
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
  /** The plan version is no longer the newest PROPOSED one (409). */
  planNotLatest: "KAZ_STA_039",
  /** Start on a ticket that is not in TODO (409). */
  ticketNotTodo: "KAZ_STA_040",
  /** Start on a ticket whose plan is approved (409). */
  planApproved: "KAZ_STA_041",
  /** The pull request used all its review fix runs (409). */
  fixCapReached: "KAZ_STA_042",
  /** The ticket is done, so no review is sent to the agent (409). */
  ticketDone: "KAZ_STA_044",
  /**
   * A send named another held head than the run is held on, or the run was
   * held after the panel read it; the hold stays (409).
   */
  heldOnOtherHead: "KAZ_STA_045",
  /** Another send queued a fix run while the comments were read; this send stored nothing (409). */
  reviewSentMeanwhile: "KAZ_STA_046",
  /**
   * A retry of a fix run found the run held when it got its locks, so it
   * released nothing; the hold stays until a person releases it (409).
   */
  heldDuringRetry: "KAZ_STA_047",
  /** The run's agent is no longer assigned or can no longer start (422). */
  agentNotStartable: "KAZ_VAL_066",
  /** A rejection without a comment (422). */
  commentRequired: "KAZ_VAL_081",
  /** A selected comment no longer counts toward a fix (422). */
  commentsNotCounting: "KAZ_VAL_082",
  /** The run does not exist on this ticket (404). */
  runNotFound: "KAZ_NOT_022",
  /** The ticket has no open pull request of an agent run (404). */
  noPullRequest: "KAZ_NOT_030",
  /** The organization has no GitHub connection, so no review is sent (404). */
  githubNotConnected: "KAZ_NOT_016",
  /** The ticket has no such plan version (404). */
  planNotFound: "KAZ_NOT_033",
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

/**
 * The GitHub list a review comment comes from: a whole review, a diff
 * comment or a conversation comment. Each list has IDs of its own, so a
 * comment is named by its kind and its ID together.
 */
export const AgentReviewCommentKindSchema = z.enum(["REVIEW", "REVIEW_COMMENT", "ISSUE_COMMENT"]);
export type AgentReviewCommentKind = z.infer<typeof AgentReviewCommentKindSchema>;
export const AgentReviewCommentKind = AgentReviewCommentKindSchema.enum;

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

/** One counting review comment of a send, named by its kind and its GitHub ID. */
export const agentReviewSendCommentRequestSchema = z.object({
  kind: AgentReviewCommentKindSchema,
  id: z.number().int(),
});

/** The counting review comments the reader chose for the agent's next FIX run. */
export const agentReviewSendRequestSchema = z.object({
  comments: z.array(agentReviewSendCommentRequestSchema).min(1).max(REVIEW_COMMENT_SELECTION_MAX),
  /**
   * The held head of the pull request the send dialog showed, while it showed
   * a held run; null otherwise. The send releases a held run only on this head.
   */
  heldHeadSha: z.string().regex(HELD_HEAD_SHA_PATTERN).nullable(),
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
  /** Null while undecided, or when the decider has no name. */
  decidedByFirstName: z.string().nullable(),
  decidedByLastName: z.string().nullable(),
  /** Null while undecided. */
  decidedAt: z.string().nullable(),
  /** Null when the decider gave none. */
  decisionComment: z.string().nullable(),
  /** True when the ticket's title or description changed after the plan run read them. */
  ticketChanged: z.boolean(),
  /** The title the plan run read; null when that run is gone. */
  servedTitle: z.string().nullable(),
  /** The description the plan run read; null when it had none. */
  servedDescription: z.string().nullable(),
});

/**
 * The pull request the ticket's agent opened, with its CI and fix loop state:
 * the open one, or else the newest one, which may be MERGED or CLOSED.
 */
export const agentPullRequestResponseSchema = z.object({
  repositoryFullName: z.string(),
  number: z.number(),
  url: z.string(),
  headBranch: z.string(),
  /** Null until GitHub reported a head. */
  headSha: z.string().nullable(),
  /** Null until GitHub reported who opened it. */
  authorLogin: z.string().nullable(),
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
  /** The agent configuration paths that held the run; empty when nothing is held. */
  heldPaths: z.array(z.string()),
  /** The head commit the hold is bound to; null when nothing is held. */
  heldHeadSha: z.string().nullable(),
});

/**
 * A review, a diff comment or a conversation comment on the open pull
 * request that counts toward the next FIX run.
 */
export const agentReviewCommentResponseSchema = z.object({
  /** The GitHub list the comment comes from; with `id` it names the comment. */
  kind: AgentReviewCommentKindSchema,
  /** GitHub's ID of the review or comment, unique only within its kind. */
  id: z.number(),
  url: z.string(),
  /** Null for a deleted GitHub account. */
  authorLogin: z.string().nullable(),
  /** The file a diff comment is on; null for a whole review or a conversation comment. */
  path: z.string().nullable(),
  /** GitHub's list gives no line, so the server always sends null. */
  line: z.number().nullable(),
  /** Null for a review that asks for changes without text. */
  body: z.string().nullable(),
  /** The author may be an agent: its login belongs to a person who owns an agent with a run on the pull request. */
  agentPossible: z.boolean(),
});

/** Everything the agent panel of one ticket shows. */
export const agentWorkResponseSchema = z.object({
  runs: z.array(agentRunResponseSchema),
  plans: z.array(agentPlanResponseSchema),
  pullRequest: agentPullRequestResponseSchema.nullable(),
  /** Empty unless the pull request is OPEN. */
  reviewComments: z.array(agentReviewCommentResponseSchema),
  /**
   * True when the reader is an approver: a person, not an agent, with the
   * organization role ADMIN or OWNER and the board role MEMBER or higher.
   */
  callerCanDecide: z.boolean(),
  /**
   * True when the pull request is open but its review comments cannot be
   * shown: the organization has no GitHub connection, or GitHub could not be
   * read. The list is then empty, never partial.
   */
  reviewCommentsUnavailable: z.boolean(),
});

/**
 * The outcome of "send review": 201 with the queued FIX run, or 202 with
 * `fixPending` and no run while another run is open; the FIX run follows
 * when that run ends.
 */
export const agentReviewSendResponseSchema = z.object({
  fixPending: z.boolean(),
  run: agentRunResponseSchema.nullable(),
  /** The number of comments sent. */
  commentCount: z.number(),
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
export type AgentReviewSendCommentRequest = z.infer<typeof agentReviewSendCommentRequestSchema>;
export type AgentReviewSendRequest = z.infer<typeof agentReviewSendRequestSchema>;
export type AgentRunResponse = z.infer<typeof agentRunResponseSchema>;
export type AgentPlanVersionResponse = z.infer<typeof agentPlanVersionResponseSchema>;
export type AgentPlanResponse = z.infer<typeof agentPlanResponseSchema>;
export type AgentPullRequestResponse = z.infer<typeof agentPullRequestResponseSchema>;
export type AgentReviewCommentResponse = z.infer<typeof agentReviewCommentResponseSchema>;
export type AgentWorkResponse = z.infer<typeof agentWorkResponseSchema>;
export type AgentReviewSendResponse = z.infer<typeof agentReviewSendResponseSchema>;
export type AgentPlanDecisionFormValues = z.infer<typeof agentPlanDecisionFormSchema>;
