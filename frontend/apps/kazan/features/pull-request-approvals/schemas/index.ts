import { z } from "zod";
import { PULL_REQUEST_ERROR_CODES } from "@/features/pull-requests/schemas";
import { AGENT_ACTION_REFUSED_CODE } from "@/lib/agent-member";
import { parsePullRequestReference } from "../lib/pull-request-reference";

// ── Limits (mirror the approval requests on the server) ─────────────

/** Longest repository name the server accepts. */
export const PULL_REQUEST_APPROVAL_REPOSITORY_MAX = 200;
/** A full commit SHA as GitHub writes it; the server refuses any other form of `headSha`. */
export const HEAD_SHA_PATTERN = /^[0-9a-f]{40}$/;
/** Characters of a commit SHA shown in text, as GitHub shortens it. */
export const SHORT_SHA_LENGTH = 7;

// ── Error codes the client reacts to ────────────────────────────────

export const PULL_REQUEST_APPROVAL_ERROR_CODES = {
  /**
   * The approver may not approve this pull request (403). `errorValues.reason`
   * names why, as a `PullRequestApprovalRefusal`.
   */
  refused: "KAZ_SEC_012",
  /** An agent called; a person approves (403). */
  agentRefused: AGENT_ACTION_REFUSED_CODE,
  /** The caller is below MEMBER in the organization (403). */
  roleRefused: "ORG_SEC_003",
  /**
   * The approval met a changed state (409). With `errorValues.currentHeadSha`
   * the head moved since the approver looked, and `errorValues.headSha` holds
   * the head that was sent. Without it another approval of the same head is
   * being completed, so trying again in a moment settles it.
   */
  conflict: "GEN_STA_001",
  /** The head is approved already, possibly by a parallel approval (409). */
  alreadyApproved: "GEN_STA_004",
  /**
   * A refused request (422). `errorValues` names the cause: `commitSha` for a
   * commit whose author has no GitHub login, `commitLimit` for more commits
   * than GitHub lists, `repository` for a repository not in the approval
   * list, any other field for a malformed request.
   */
  validation: PULL_REQUEST_ERROR_CODES.validation,
  /** GitHub is not set up for the reader's organization (404). */
  githubNotConfigured: PULL_REQUEST_ERROR_CODES.githubNotConfigured,
  /** GitHub has no such pull request (404). */
  pullRequestNotFound: PULL_REQUEST_ERROR_CODES.pullRequestNotFound,
  /** The approvals App that posts the check is not configured (500). */
  approvalsAppNotConfigured: "GHB_INT_001",
  /**
   * GitHub unreachable, timed out or answered 5xx (502). On an approval the
   * check may have been created; the next approval of the head completes it.
   */
  githubUnreachable: PULL_REQUEST_ERROR_CODES.githubUnreachable,
  /** GitHub refused an App's credentials (502). */
  githubCredentialsRefused: PULL_REQUEST_ERROR_CODES.githubCredentialsRefused,
  /** GitHub's rate limit is reached (503). */
  githubRateLimited: PULL_REQUEST_ERROR_CODES.githubRateLimited,
} as const;

/** The `errorValues` keys the refusals carry. */
export const PULL_REQUEST_APPROVAL_ERROR_VALUES = {
  reason: "reason",
  commitSha: "commitSha",
  commitLimit: "commitLimit",
  repository: "repository",
  currentHeadSha: "currentHeadSha",
} as const;

// ── Enum Schemas ────────────────────────────────────────────────────

/**
 * Why the reader cannot approve the pull request at its head, in the order
 * the server checks: the first that applies is the one it names.
 */
export const PullRequestApprovalRefusalSchema = z.enum([
  "NO_GITHUB_LOGIN",
  "COMMITS_INCOMPLETE",
  "COMMIT_WITHOUT_LOGIN",
  "PULL_REQUEST_AUTHOR",
  "PUSHER",
  "COMMIT_AUTHOR",
  "AGENT_OWNER",
  "ALREADY_APPROVED",
]);
export type PullRequestApprovalRefusal = z.infer<typeof PullRequestApprovalRefusalSchema>;
export const PullRequestApprovalRefusal = PullRequestApprovalRefusalSchema.enum;

// ── Request Schemas ─────────────────────────────────────────────────

/** The pull request whose approval view is read. */
export const pullRequestApprovalQueryParamsSchema = z.object({
  /** `owner/name`; it must be in the approval list. */
  repository: z.string().min(1).max(PULL_REQUEST_APPROVAL_REPOSITORY_MAX),
  number: z.number().int().positive(),
});

/**
 * An approval of the head commit the approver saw. Authors, pushers,
 * commits and changed files are read by the server, never sent.
 */
export const pullRequestApprovalRequestSchema = pullRequestApprovalQueryParamsSchema.extend({
  headSha: z.string().regex(HEAD_SHA_PATTERN),
});

// ── Response Schemas ────────────────────────────────────────────────

/** A stored approval of one head commit. */
export const pullRequestApprovalResponseSchema = z.object({
  id: z.string(),
  /** `owner/name`, as the approval list spells it. */
  repositoryFullName: z.string(),
  number: z.number(),
  headSha: z.string(),
  /**
   * GitHub's id of the "Kazan human approval" check run. Null while GitHub
   * has not confirmed the check: the head then counts as not approved.
   */
  checkRunId: z.number().nullable(),
  /** The agent configuration paths the approver was warned about. */
  warnings: z.array(z.string()),
  approvedAt: z.string(),
  approvedById: z.string(),
  approvedByFirstName: z.string().nullable(),
  approvedByLastName: z.string().nullable(),
});

/**
 * One pull request at its current head: the people GitHub and Kazan connect
 * to it, the agent configuration it changes, the approval of this head, and
 * whether the reader may approve. A new push moves the head, so `approval`
 * is null again.
 */
export const pullRequestApprovalViewResponseSchema = z.object({
  repositoryFullName: z.string(),
  number: z.number(),
  /** The head commit an approval is bound to. */
  headSha: z.string(),
  authorLogin: z.string(),
  /** Logins that opened or pushed to the pull request, as GitHub reported them to Kazan, sorted. */
  pusherLogins: z.array(z.string()),
  /** Logins that authored a commit, each once, in commit order. */
  commitAuthorLogins: z.array(z.string()),
  /** Changed agent configuration paths. */
  warnings: z.array(z.string()),
  /** False when GitHub listed only part of the changed files, so `warnings` may miss some. */
  changedFilesComplete: z.boolean(),
  /** Key of the ticket of the agent run that opened the pull request. */
  linkedTicketKey: z.string().nullable(),
  approval: pullRequestApprovalResponseSchema.nullable(),
  canApprove: z.boolean(),
  /** Null when `canApprove` is true. */
  reason: PullRequestApprovalRefusalSchema.nullable(),
});

// ── Form Schema ─────────────────────────────────────────────────────
// The messages are i18n keys, resolved by `FormMessage`.

/** The field that opens a pull request by its GitHub URL or `owner/name#42`. */
export const pullRequestReferenceFormSchema = z.object({
  reference: z
    .string()
    .trim()
    .min(1, "pullRequestApprovals.open.required")
    .refine((value) => parsePullRequestReference(value) !== null, "pullRequestApprovals.open.invalid"),
});

// ── Inferred Types ──────────────────────────────────────────────────

export type PullRequestApprovalQueryParams = z.infer<typeof pullRequestApprovalQueryParamsSchema>;
export type PullRequestApprovalRequest = z.infer<typeof pullRequestApprovalRequestSchema>;
export type PullRequestApprovalResponse = z.infer<typeof pullRequestApprovalResponseSchema>;
export type PullRequestApprovalViewResponse = z.infer<typeof pullRequestApprovalViewResponseSchema>;
export type PullRequestReferenceFormValues = z.infer<typeof pullRequestReferenceFormSchema>;
