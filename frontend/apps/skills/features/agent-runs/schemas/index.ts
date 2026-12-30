import { z } from "zod";

import { PlanReviewStateSchema } from "@/features/plans/schemas";

// ── Limits ─────────────────────────────────────────────────────────
// The limits equal the server's; the server stays the authority.

/** PLAN runs a ticket may start in {@link PLAN_RUN_CAP_WINDOW_HOURS} hours. */
export const PLAN_RUN_CAP = 3;
export const PLAN_RUN_CAP_WINDOW_HOURS = 24;
/** Most runs one page of `GET /skills/runs` may hold. */
export const AGENT_RUN_PAGE_SIZE_MAX = 50;

// ── Error codes the page reacts to ─────────────────────────────────

/**
 * The refusals of the agent run endpoints, keyed by the name of their words in
 * the `agentRuns.errors` messages. A code that is not listed reads as every
 * other refusal in Skills reads.
 */
export const AGENT_RUN_ERROR_CODES = {
  /** An agent called; only a person starts, retries or cancels (403). */
  agentRefused: "AGT_SEC_002",
  /**
   * The caller is neither an organization ADMIN or OWNER nor the owner of the
   * agent concerned: on the read, an agent assigned to the ticket or with a run
   * on it; on a write, the agent it starts, cancels or retries (403).
   */
  notAdminOrAgentOwner: "GEN_SEC_003",
  /** Skills does not know the ticket on this board of the organization (404). */
  ticketNotFound: "SKL_AGW_039",
  /** The plan run cap or the retry rate is reached (429). */
  tooManyRequests: "GEN_API_004",
  /** The ticket has a queued or running agent run (409). */
  runOpen: "SKL_AGW_016",
  /** The run already ended, so it cannot be cancelled (409). */
  runNotRunning: "SKL_AGW_019",
  /** No failed, timed-out or cancelled run to retry, or the ticket is done (409). */
  nothingToRetry: "SKL_AGW_023",
  /** Start on a ticket that is not in TODO (409). */
  ticketNotTodo: "SKL_AGW_031",
  /** Start on a ticket whose plan is approved (409). */
  planApproved: "SKL_AGW_032",
  /** The agent is no longer assigned to the ticket or can no longer start (422). */
  agentNotStartable: "SKL_AGW_011",
  /** The run does not exist on this ticket (404). */
  runNotFound: "SKL_AGW_012",
} as const;

export type AgentRunErrorName = keyof typeof AGENT_RUN_ERROR_CODES;

// ── Enum Schemas ───────────────────────────────────────────────────
/**
 * What a run does: PLAN proposes a plan, BUILD builds the approved plan, FIX
 * answers review comments and CI_FIX repairs failed checks on its pull request.
 * DUTY works on a standing duty, so it belongs to no ticket.
 */
export const AgentRunKindSchema = z.enum(["PLAN", "BUILD", "FIX", "CI_FIX", "DUTY"]);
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

/** The ticket's status in Kazan, by the names Kazan gives its statuses. */
export const TicketStatusSchema = z.enum([
  "TODO",
  "IN_PROGRESS",
  "WAITING_FOR_THIRD_PARTY",
  "IN_REVIEW",
  "DONE",
]);
export type TicketStatus = z.infer<typeof TicketStatusSchema>;
export const TicketStatus = TicketStatusSchema.enum;

/** The routine's answer to a fire of a run. */
export const RoutineFireStatusSchema = z.enum(["FIRED", "FAILED", "RATE_LIMITED", "UNAUTHORIZED"]);
export type RoutineFireStatus = z.infer<typeof RoutineFireStatusSchema>;
export const RoutineFireStatus = RoutineFireStatusSchema.enum;

// ── Request Schemas ─────────────────────────────────────────────────
/**
 * `GET /skills/runs`: 1-based page, newest run first. An admin or owner lists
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

// ── Response Schemas ────────────────────────────────────────────────
/** One agent run. */
export const agentRunResponseSchema = z.object({
  id: z.string(),
  /** Null for a DUTY run, which has no ticket. */
  ticketId: z.string().nullish(),
  agentUserId: z.string(),
  /** The agent's display name, kept after the agent is deleted; null only when no user has the id. */
  agentName: z.string().nullish(),
  kind: AgentRunKindSchema,
  state: AgentRunStateSchema,
  /** The approved plan version a BUILD run works from; null for a PLAN run. */
  planId: z.string().nullish(),
  /** The session that runs it, once a fire or start stored one. */
  sessionUrl: z.string().nullish(),
  /**
   * The Claude Code session id of the Skills session that recorded the run's
   * session, the key of its session page; null until Skills holds that recording.
   */
  skillsSessionId: z.string().nullish(),
  /** The run is running and its session waits for a person, as an idle session does. */
  waiting: z.boolean(),
  /** Why the run failed or was cancelled, as the agent or the server wrote it. */
  failureReason: z.string().nullish(),
  /**
   * What went wrong beyond the reason, in at most 2000 characters, as the
   * run's agent session wrote it; shown as plain text. Null when none was
   * given, for a run that did not fail, and when the reader may not read the
   * run's session.
   */
  failureDetail: z.string().nullish(),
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
  /** The ticket's AGENT plan in Skills, where a person approves it or requests changes. */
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

/** Why a queued run has not started yet. */
export const agentRunQueueResponseSchema = z.object({
  /**
   * The answer to the latest fire; null before the first fire, while a fire is
   * in flight, and after a refused fire was reset.
   */
  fireStatus: RoutineFireStatusSchema.nullish(),
  /** Fires that count against the run's limit; a rate-limited fire is given back. */
  fireCount: z.number(),
  /** The ticket this build is held for, because both change the same files. */
  waitingForTicketId: z.string().nullish(),
  /** Its key, also of a deleted ticket; null when held for none or the row is gone. */
  waitingForTicketKey: z.string().nullish(),
});

/** One run as the organization's run list shows it. */
export const agentRunListResponseSchema = z.object({
  id: z.string(),
  kind: AgentRunKindSchema,
  state: AgentRunStateSchema,
  agentUserId: z.string(),
  /** Kept after the agent is deleted; null only when no user has the id. */
  agentName: z.string().nullish(),
  /** Null when the ticket's row is gone, and for a DUTY run, which has no ticket. */
  ticketId: z.string().nullish(),
  /** Kept for a deleted ticket too. */
  ticketKey: z.string().nullish(),
  boardId: z.string().nullish(),
  createdAt: z.string(),
  startedAt: z.string().nullish(),
  finishedAt: z.string().nullish(),
  /** The Claude Code session id of the run's recorded session, the key of its session page. */
  skillsSessionId: z.string().nullish(),
  /** The run is running and its session waits for a person, as an idle session does. */
  waiting: z.boolean(),
  /** The pull request the run opened. */
  pullRequestUrl: z.string().nullish(),
  /** Null unless the run is QUEUED. */
  queue: agentRunQueueResponseSchema.nullish(),
  /** The reason code of a failed or cancelled run, as the ticket's runs show it. */
  failureReason: z.string().nullish(),
  /** The ticket's current title, also of a deleted ticket; null when its row is gone. */
  ticketTitle: z.string().nullish(),
  /**
   * The number, state and CI verdict of the pull request the run opened,
   * the one `pullRequestUrl` links; null together when it opened none.
   */
  pullRequestNumber: z.number().int().nullish(),
  pullRequestState: AgentPullRequestStateSchema.nullish(),
  pullRequestCiState: AgentPullRequestCiStateSchema.nullish(),
});

/**
 * The pull request the ticket's agent opened, with its CI state: the open
 * one, or else the newest one, which may be MERGED or CLOSED.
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
  /** Pushes GitHub reported on it since it was linked. */
  fixRunsUsed: z.number(),
  /** The push that reaches this count moves the ticket back to TODO for a person. */
  maxFixRuns: z.number(),
  /**
   * The head commit on which Skills last reported merge conflicts to the agent;
   * it stays when the head moves on. Null before the first report.
   */
  conflictHeadSha: z.string().nullish(),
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
  /**
   * The agents assigned to the ticket that the reader may start, ordered by
   * name: every one for an organization ADMIN or OWNER, else the ones the
   * reader owns; empty for an agent caller. A start can still be refused for
   * the ticket's state, an open run or an agent without a routine.
   */
  startableAgents: z.array(agentRefSchema),
  /** Why the ticket's QUEUED run has not started; null without one. */
  queue: agentRunQueueResponseSchema.nullish(),
  /** The ticket's key, also of a deleted ticket. */
  ticketKey: z.string(),
  /** The ticket's current title. */
  ticketTitle: z.string().nullish(),
  /** The ticket's current status in Kazan. */
  ticketStatus: TicketStatusSchema.nullish(),
  /**
   * True when the reader may approve the plan or request changes: a person
   * who is an ADMIN or OWNER of the organization, not an agent.
   */
  callerCanDecide: z.boolean().optional(),
});

// ── Inferred Types ──────────────────────────────────────────────────
export type AgentRunQueryRequest = z.infer<typeof agentRunQueryRequestSchema>;
export type AgentRunQueueResponse = z.infer<typeof agentRunQueueResponseSchema>;
export type AgentRunListResponse = z.infer<typeof agentRunListResponseSchema>;
export type AgentRunStartRequest = z.infer<typeof agentRunStartRequestSchema>;
export type AgentRunResponse = z.infer<typeof agentRunResponseSchema>;
export type AgentPlanResponse = z.infer<typeof agentPlanResponseSchema>;
export type AgentPullRequestResponse = z.infer<typeof agentPullRequestResponseSchema>;
export type AgentRef = z.infer<typeof agentRefSchema>;
export type AgentWorkResponse = z.infer<typeof agentWorkResponseSchema>;
