import { z } from "zod";

import { PlanReviewStateSchema } from "@/features/plans/schemas";

// ── Limits ─────────────────────────────────────────────────────────
// The limits equal the server's; the server stays the authority.

/** Most review comments one "send review" request may name. */
export const REVIEW_COMMENT_SELECTION_MAX = 100;
/** A full commit SHA, the only form of a held head the server accepts in "send review". */
export const HELD_HEAD_SHA_PATTERN = /^[0-9a-fA-F]{40}$/;
/** PLAN runs a ticket may start in {@link PLAN_RUN_CAP_WINDOW_HOURS} hours. */
export const PLAN_RUN_CAP = 3;
export const PLAN_RUN_CAP_WINDOW_HOURS = 24;
/** The length of a commit SHA as the page shows it. */
export const SHORT_SHA_LENGTH = 7;
/** Most runs one page of `GET /kaya/runs` may hold. */
export const AGENT_RUN_PAGE_SIZE_MAX = 50;

// ── Error codes the page reacts to ─────────────────────────────────

/**
 * The refusals of the agent run endpoints, keyed by the name of their words in
 * `agent-run-errors.ts`. A code that is not listed reads as every other
 * refusal in Kaya reads.
 */
export const AGENT_RUN_ERROR_CODES = {
  /** An agent called; only a person starts, retries, cancels or sends a review (403). */
  agentRefused: "AGT_SEC_002",
  /**
   * The caller is neither an organization ADMIN or OWNER nor the owner of the
   * agent concerned: on the read, an agent assigned to the ticket or with a run
   * on it; on a write, the agent it starts, cancels, retries or sends the
   * review to (403).
   */
  notAdminOrAgentOwner: "GEN_SEC_003",
  /** Kaya does not know the ticket on this board of the organization (404). */
  ticketNotFound: "KAY_AGW_039",
  /** The plan run cap or the retry rate is reached (429). */
  tooManyRequests: "GEN_API_004",
  /** The ticket has a queued or running agent run (409). */
  runOpen: "KAY_AGW_016",
  /** The run already ended, so it cannot be cancelled (409). */
  runNotRunning: "KAY_AGW_019",
  /** No failed, timed-out or cancelled run to retry, or the ticket is done (409). */
  nothingToRetry: "KAY_AGW_023",
  /** No run is held on the pull request, possibly released by someone else (409). */
  notHeld: "KAY_AGW_027",
  /** The agent has no active owner or no routine; a held run stays held (409). */
  notFireable: "KAY_AGW_028",
  /** The pull request moved to a head that changes agent configuration again (409). */
  heldAgain: "KAY_AGW_029",
  /** Start on a ticket that is not in TODO (409). */
  ticketNotTodo: "KAY_AGW_031",
  /** Start on a ticket whose plan is approved (409). */
  planApproved: "KAY_AGW_032",
  /** The pull request used all its review fix runs (409). */
  fixCapReached: "KAY_AGW_033",
  /** The ticket is done, so no review is sent to the agent (409). */
  ticketDone: "KAY_AGW_035",
  /**
   * A send named another held head than the run is held on, or the run was
   * held after the page read it; the hold stays (409).
   */
  heldOnOtherHead: "KAY_AGW_036",
  /** Another send queued a fix run while the comments were read; this send stored nothing (409). */
  reviewSentMeanwhile: "KAY_AGW_037",
  /**
   * A retry of a fix run found the run held when it got its locks, so it
   * released nothing; the hold stays until a person releases it (409).
   */
  heldDuringRetry: "KAY_AGW_038",
  /** The agent is no longer assigned to the ticket or can no longer start (422). */
  agentNotStartable: "KAY_AGW_011",
  /** A selected comment no longer counts toward a fix (422). */
  commentsNotCounting: "KAY_AGW_008",
  /** The run does not exist on this ticket (404). */
  runNotFound: "KAY_AGW_012",
  /** The ticket has no open pull request of an agent run (404). */
  noPullRequest: "KAY_AGW_014",
  /** The organization has no GitHub connection, so no review is sent (404). */
  githubNotConnected: "KAY_AGW_040",
} as const;

export type AgentRunErrorName = keyof typeof AGENT_RUN_ERROR_CODES;

// ── Enum Schemas ───────────────────────────────────────────────────
export const AgentRunKindSchema = z.enum(["PLAN", "BUILD", "FIX", "CI_FIX"]);
export type AgentRunKind = z.infer<typeof AgentRunKindSchema>;
export const AgentRunKind = AgentRunKindSchema.enum;

export const AgentRunStateSchema = z.enum([
  "QUEUED",
  "RUNNING",
  "SUCCEEDED",
  "FAILED",
  "TIMED_OUT",
  "CANCELLED",
]);
export type AgentRunState = z.infer<typeof AgentRunStateSchema>;
export const AgentRunState = AgentRunStateSchema.enum;

export const AgentPullRequestStateSchema = z.enum(["OPEN", "MERGED", "CLOSED"]);
export type AgentPullRequestState = z.infer<typeof AgentPullRequestStateSchema>;
export const AgentPullRequestState = AgentPullRequestStateSchema.enum;

export const AgentPullRequestCiStateSchema = z.enum(["PENDING", "GREEN", "RED", "NONE"]);
export type AgentPullRequestCiState = z.infer<typeof AgentPullRequestCiStateSchema>;
export const AgentPullRequestCiState = AgentPullRequestCiStateSchema.enum;

/**
 * The GitHub list a review comment comes from: a whole review, a diff
 * comment or a conversation comment. Each list has ids of its own, so a
 * comment is named by its kind and its id together.
 */
export const AgentReviewCommentKindSchema = z.enum(["REVIEW", "REVIEW_COMMENT", "ISSUE_COMMENT"]);
export type AgentReviewCommentKind = z.infer<typeof AgentReviewCommentKindSchema>;
export const AgentReviewCommentKind = AgentReviewCommentKindSchema.enum;

// ── Request Schemas ─────────────────────────────────────────────────
/**
 * `GET /kaya/runs`: 1-based page, newest run first. An admin or owner lists
 * every run of the organization, anyone else the runs of the agents they own.
 */
export const agentRunQueryRequestSchema = z.object({
  page: z.number().int().min(1).optional(),
  amount: z.number().int().min(1).max(AGENT_RUN_PAGE_SIZE_MAX).optional(),
  agentUserId: z.string().optional(),
  state: AgentRunStateSchema.optional(),
  kind: AgentRunKindSchema.optional(),
});

/** Starts a PLAN run of one assigned agent on a ticket in TODO. */
export const agentRunStartRequestSchema = z.object({
  agentUserId: z.string().min(1),
});

/** One counting review comment of a send, named by its kind and its GitHub id. */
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
/** One agent run. */
export const agentRunResponseSchema = z.object({
  id: z.string(),
  ticketId: z.string(),
  agentUserId: z.string(),
  /** The agent's display name; null only when the agent is gone. */
  agentName: z.string().nullish(),
  kind: AgentRunKindSchema,
  state: AgentRunStateSchema,
  /** The approved plan version a BUILD or fix run works from; null for a PLAN run. */
  planId: z.string().nullish(),
  /** The session that runs it, once a fire or start stored one. */
  sessionUrl: z.string().nullish(),
  /**
   * The Claude Code session id of the Kaya session that recorded the run's
   * session, the key of its session page; null until Kaya holds that recording.
   */
  kayaSessionId: z.string().nullish(),
  /** The run is running and its session waits for a person, as an idle session does. */
  waiting: z.boolean(),
  /** Why the run failed or was cancelled, as the agent or the server wrote it. */
  failureReason: z.string().nullish(),
  /** The path of the workflow the run's kind follows; null for a kind without one. */
  workflowPath: z.string().nullable(),
  /**
   * The number of the verified release the session's CLI read the workflow
   * from, as the CLI reported it at the start; null until reported. A record,
   * not a gate: the server checks the release itself before the run starts.
   */
  releaseNumber: z.number().int().nullable(),
  createdAt: z.string(),
  startedAt: z.string().nullish(),
  deadlineAt: z.string().nullish(),
  finishedAt: z.string().nullish(),
});

/** One version of the plan an agent proposed for the ticket. */
export const agentPlanResponseSchema = z.object({
  /** The plan version, which the ticket's runs name. */
  id: z.string(),
  /** The ticket's AGENT plan in Kaya, where a person approves it or requests changes. */
  planId: z.string().nullish(),
  versionNumber: z.number(),
  repositoryFullName: z.string(),
  /** The plan as the agent wrote it; shown as plain text. */
  content: z.string(),
  sha256: z.string(),
  /** The paths the agent said it would change. */
  fileScope: z.array(z.string()),
  /** The review state of the ticket's plan on its newest version; null on every older version. */
  reviewState: PlanReviewStateSchema.nullish(),
  /**
   * The newest approval or change request on this version: null while
   * undecided, or when the decider has no name.
   */
  decidedByFirstName: z.string().nullish(),
  decidedByLastName: z.string().nullish(),
  /** Null while undecided. */
  decidedAt: z.string().nullish(),
  /** Null when the decider gave none. */
  decisionComment: z.string().nullish(),
  createdAt: z.string(),
  /** True when the ticket's title or description changed after the plan run read them. */
  ticketChanged: z.boolean(),
  /** The title the plan run read; null when that run is gone. */
  servedTitle: z.string().nullish(),
  /** The description the plan run read; null when it had none. */
  servedDescription: z.string().nullish(),
});

/** One run as the organization's run list shows it. */
export const agentRunListResponseSchema = z.object({
  id: z.string(),
  kind: AgentRunKindSchema,
  state: AgentRunStateSchema,
  agentUserId: z.string(),
  /** Null when the agent is gone. */
  agentName: z.string().nullish(),
  /** Null when the ticket's row is gone. */
  ticketId: z.string().nullish(),
  /** Kept for a deleted ticket too. */
  ticketKey: z.string().nullish(),
  boardId: z.string().nullish(),
  createdAt: z.string(),
  startedAt: z.string().nullish(),
  finishedAt: z.string().nullish(),
  /** The Claude Code session id of the run's recorded session, the key of its session page. */
  kayaSessionId: z.string().nullish(),
  /** The run is running and its session waits for a person, as an idle session does. */
  waiting: z.boolean(),
  /**
   * The pull request the run opened; for a fix run, the ticket's newest pull
   * request opened before the run was queued.
   */
  pullRequestUrl: z.string().nullish(),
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
  headSha: z.string().nullish(),
  /** Null until GitHub reported who opened it. */
  authorLogin: z.string().nullish(),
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
  heldRunKind: AgentRunKindSchema.nullish(),
  /** The agent configuration paths that held the run; empty when nothing is held. */
  heldPaths: z.array(z.string()),
  /** The head commit the hold is bound to; null when nothing is held. */
  heldHeadSha: z.string().nullish(),
});

/**
 * A review, a diff comment or a conversation comment on the open pull
 * request that counts toward the next FIX run.
 */
export const agentReviewCommentResponseSchema = z.object({
  /** The GitHub list the comment comes from; with `id` it names the comment. */
  kind: AgentReviewCommentKindSchema,
  /** GitHub's id of the review or comment, unique only within its kind. */
  id: z.number(),
  url: z.string(),
  /** Null for a deleted GitHub account. */
  authorLogin: z.string().nullish(),
  /** The file a diff comment is on; null for a whole review or a conversation comment. */
  path: z.string().nullish(),
  /** GitHub's list gives no line, so the server sends null. */
  line: z.number().nullish(),
  /** Null for a review that asks for changes without text. */
  body: z.string().nullish(),
  /** The author may be an agent: its login belongs to a person who owns an agent with a run on the pull request. */
  agentPossible: z.boolean(),
});

/** An agent by the id a start names and the name its runs show. */
export const agentRefSchema = z.object({
  id: z.string(),
  name: z.string(),
});

/** Everything the run page of one ticket shows. */
export const agentWorkResponseSchema = z.object({
  /** Newest first. */
  runs: z.array(agentRunResponseSchema),
  /** Newest first. */
  plans: z.array(agentPlanResponseSchema),
  pullRequest: agentPullRequestResponseSchema.nullish(),
  /** Empty unless the pull request is OPEN. */
  reviewComments: z.array(agentReviewCommentResponseSchema),
  /**
   * True when the pull request is open but its review comments cannot be
   * shown: the organization has no GitHub connection, or GitHub could not be
   * read. The list is then empty, never partial.
   */
  reviewCommentsUnavailable: z.boolean(),
  /**
   * The agents assigned to the ticket that the reader may start, ordered by
   * name: every one for an organization ADMIN or OWNER, else the ones the
   * reader owns; empty for an agent caller. A start can still be refused for
   * the ticket's state, an open run or an agent without a routine.
   */
  startableAgents: z.array(agentRefSchema),
});

/**
 * The outcome of "send review": 201 with the queued FIX run, or 202 with
 * `fixPending` and no run while another run is open; the FIX run follows
 * when that run ends.
 */
export const agentReviewSendResponseSchema = z.object({
  fixPending: z.boolean(),
  run: agentRunResponseSchema.nullish(),
  /** The number of comments sent. */
  commentCount: z.number(),
});

// ── Inferred Types ──────────────────────────────────────────────────
export type AgentRunQueryRequest = z.infer<typeof agentRunQueryRequestSchema>;
export type AgentRunListResponse = z.infer<typeof agentRunListResponseSchema>;
export type AgentRunStartRequest = z.infer<typeof agentRunStartRequestSchema>;
export type AgentReviewSendCommentRequest = z.infer<typeof agentReviewSendCommentRequestSchema>;
export type AgentReviewSendRequest = z.infer<typeof agentReviewSendRequestSchema>;
export type AgentRunResponse = z.infer<typeof agentRunResponseSchema>;
export type AgentPlanResponse = z.infer<typeof agentPlanResponseSchema>;
export type AgentPullRequestResponse = z.infer<typeof agentPullRequestResponseSchema>;
export type AgentReviewCommentResponse = z.infer<typeof agentReviewCommentResponseSchema>;
export type AgentRef = z.infer<typeof agentRefSchema>;
export type AgentWorkResponse = z.infer<typeof agentWorkResponseSchema>;
export type AgentReviewSendResponse = z.infer<typeof agentReviewSendResponseSchema>;
