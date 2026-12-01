import { describe, expect, test } from "bun:test";
import { ApiError } from "@oba/shared/api/axios";
import en from "@/locales/en.json";
import nl from "@/locales/nl.json";
import tr from "@/locales/tr.json";
import {
  AGENT_WORK_ERROR_CODES,
  agentPlanDecisionFormSchema,
  agentReviewSendRequestSchema,
  type AgentPlanResponse,
  type AgentRunResponse,
  type AgentWorkResponse,
} from "../schemas";
import { agentWorkErrorMessage } from "./agent-work-errors";
import {
  agentConfigCommentsFirst,
  awaitsDecisionRun,
  canRetry,
  decidablePlan,
  planRunsInWindow,
  reviewCommentKey,
  reviewSendRequest,
  reviewSentMessageKey,
  startBlock,
} from "./agent-work-state";

const NOW = Date.parse("2026-12-01T12:00:00Z");
const HOUR = 60 * 60 * 1000;
const HEAD_SHA = "0123456789abcdef0123456789abcdef01234567";

function run(overrides: Partial<AgentRunResponse> = {}): AgentRunResponse {
  return {
    id: "run-1",
    ticketId: "ticket-1",
    agentUserId: "agent-1",
    kind: "PLAN",
    state: "SUCCEEDED",
    planId: null,
    sessionUrl: null,
    failureReason: null,
    createdAt: new Date(NOW - HOUR).toISOString(),
    startedAt: null,
    deadlineAt: null,
    finishedAt: null,
    ...overrides,
  };
}

function plan(
  versionNumber: number,
  state: AgentPlanResponse["state"],
  overrides: Partial<AgentPlanResponse> = {},
): AgentPlanResponse {
  return {
    id: `plan-${versionNumber}`,
    versionNumber,
    sha256: "0".repeat(64),
    state,
    repositoryFullName: "acme/api",
    content: "Plan",
    fileScope: [],
    createdAt: new Date(NOW - 2 * HOUR).toISOString(),
    decidedByFirstName: null,
    decidedByLastName: null,
    decidedAt: null,
    decisionComment: null,
    ticketChanged: false,
    servedTitle: null,
    servedDescription: null,
    ...overrides,
  };
}

function work(overrides: Partial<AgentWorkResponse> = {}): AgentWorkResponse {
  return {
    runs: [],
    plans: [],
    pullRequest: null,
    reviewComments: [],
    callerCanDecide: true,
    reviewCommentsUnavailable: false,
    ...overrides,
  };
}

describe("decidablePlan", () => {
  test("is the newest version while it is PROPOSED", () => {
    expect(decidablePlan([plan(1, "REJECTED"), plan(2, "PROPOSED")])?.id).toBe("plan-2");
  });

  test("is none when an older version is PROPOSED but a newer one exists", () => {
    expect(decidablePlan([plan(2, "PROPOSED"), plan(3, "SUPERSEDED")])).toBeUndefined();
  });

  test("is none when the newest version is decided", () => {
    expect(decidablePlan([plan(1, "APPROVED")])).toBeUndefined();
  });
});

describe("startBlock", () => {
  test("refuses a ticket that is not in TODO first", () => {
    expect(startBlock(work({ runs: [run({ state: "RUNNING" })] }), "IN_PROGRESS", NOW)).toBe("notTodo");
  });

  test("refuses while a run is open", () => {
    expect(startBlock(work({ runs: [run({ state: "QUEUED" })] }), "TODO", NOW)).toBe("runOpen");
  });

  test("refuses a ticket with an approved plan, before an open run as the server does", () => {
    expect(startBlock(work({ plans: [plan(1, "APPROVED")] }), "TODO", NOW)).toBe("planApproved");
    const building = work({ plans: [plan(1, "APPROVED")], runs: [run({ kind: "BUILD", state: "RUNNING" })] });
    expect(startBlock(building, "TODO", NOW)).toBe("planApproved");
  });

  test("refuses at three plan runs in 24 hours and counts only plan runs in the window", () => {
    const recent = [run({ id: "a" }), run({ id: "b" }), run({ id: "c" })];
    expect(startBlock(work({ runs: recent }), "TODO", NOW)).toBe("capReached");
    const old = [run({ id: "a" }), run({ id: "b" }), run({ id: "c", createdAt: new Date(NOW - 25 * HOUR).toISOString() })];
    expect(planRunsInWindow([...old, run({ id: "d", kind: "BUILD" })], NOW)).toBe(2);
    expect(startBlock(work({ runs: old }), "TODO", NOW)).toBeNull();
  });
});

describe("canRetry", () => {
  test.each(["FAILED", "TIMED_OUT", "CANCELLED"] as const)("offers Retry when the newest run is %s", (state) => {
    expect(canRetry(work({ runs: [run({ id: "old", state: "SUCCEEDED" }), run({ id: "new", state, createdAt: new Date(NOW).toISOString() })] }))).toBe(true);
  });

  test("offers no Retry after a success or while a run is open", () => {
    expect(canRetry(work({ runs: [run({ state: "SUCCEEDED" })] }))).toBe(false);
    expect(canRetry(work({ runs: [run({ id: "a", state: "FAILED" }), run({ id: "b", state: "RUNNING" })] }))).toBe(false);
  });
});

describe("agentConfigCommentsFirst", () => {
  test("puts comments on agent configuration first and keeps the server's order within each group", () => {
    const comment = (id: number, path: string | null) => ({
      kind: path ? ("REVIEW_COMMENT" as const) : ("ISSUE_COMMENT" as const),
      id,
      url: "https://github.com/acme/api/pull/1",
      authorLogin: "octo",
      path,
      line: null,
      body: "Fix",
      agentPossible: false,
    });
    const ordered = agentConfigCommentsFirst(
      [comment(1, "src/a.ts"), comment(2, "AGENTS.md"), comment(3, null), comment(4, "agents/x.md")],
      new Set(["AGENTS.md", "agents/x.md"]),
    );
    expect(ordered.map((entry) => entry.id)).toEqual([2, 4, 1, 3]);
  });
});

describe("reviewCommentKey", () => {
  test("names a comment by its kind and ID, so the same ID under another kind is another comment", () => {
    expect(reviewCommentKey({ kind: "REVIEW", id: 7 })).not.toBe(reviewCommentKey({ kind: "ISSUE_COMMENT", id: 7 }));
    expect(reviewCommentKey({ kind: "REVIEW_COMMENT", id: 7 })).toBe(reviewCommentKey({ kind: "REVIEW_COMMENT", id: 7 }));
  });
});

describe("reviewSendRequest", () => {
  const chosen = [
    { kind: "REVIEW_COMMENT", id: 11 },
    { kind: "REVIEW", id: 11 },
  ] as const;

  test("names the held head of the read the dialog shows while a run is held", () => {
    const body = reviewSendRequest(chosen, { heldRunKind: "FIX", heldHeadSha: HEAD_SHA });
    expect(body).toEqual({ comments: [...chosen], heldHeadSha: HEAD_SHA });
    expect(agentReviewSendRequestSchema.safeParse(body).success).toBe(true);
  });

  test("names no head for a run held on a head that was not read, or when nothing is held", () => {
    expect(reviewSendRequest(chosen, { heldRunKind: "CI_FIX", heldHeadSha: null }).heldHeadSha).toBeNull();
    expect(reviewSendRequest(chosen, { heldRunKind: null, heldHeadSha: HEAD_SHA }).heldHeadSha).toBeNull();
    expect(agentReviewSendRequestSchema.safeParse(reviewSendRequest(chosen, { heldRunKind: null, heldHeadSha: null })).success).toBe(true);
  });
});

describe("agentPlanDecisionFormSchema", () => {
  test("a rejection needs a comment that is not blank", () => {
    const result = agentPlanDecisionFormSchema.safeParse({ decision: "REJECT", comment: "   " });
    expect(result.success).toBe(false);
    expect(result.error?.issues[0]?.message).toBe("decision.commentRequired");
  });

  test("an approval may go without a comment, and no comment may pass 10,000 characters", () => {
    expect(agentPlanDecisionFormSchema.safeParse({ decision: "APPROVE", comment: "" }).success).toBe(true);
    const long = agentPlanDecisionFormSchema.safeParse({ decision: "APPROVE", comment: "x".repeat(10001) });
    expect(long.error?.issues[0]?.message).toBe("decision.commentTooLong");
  });
});

describe("awaitsDecisionRun", () => {
  const decidedAt = new Date(NOW - 30 * 1000).toISOString();

  test("waits for the run an approval or a rejection queues", () => {
    expect(awaitsDecisionRun(work({ plans: [plan(1, "APPROVED", { decidedAt })] }), NOW)).toBe(true);
    expect(awaitsDecisionRun(work({ plans: [plan(1, "REJECTED", { decidedAt })] }), NOW)).toBe(true);
  });

  test("stops once a run was created after the decision or a run is open", () => {
    const queued = run({ kind: "BUILD", state: "SUCCEEDED", createdAt: new Date(NOW - 20 * 1000).toISOString() });
    expect(awaitsDecisionRun(work({ plans: [plan(1, "APPROVED", { decidedAt })], runs: [queued] }), NOW)).toBe(false);
    const open = run({ state: "RUNNING" });
    expect(awaitsDecisionRun(work({ plans: [plan(1, "APPROVED", { decidedAt })], runs: [open] }), NOW)).toBe(false);
  });

  test("does not wait for an undecided version or after the wait window", () => {
    expect(awaitsDecisionRun(work({ plans: [plan(1, "PROPOSED")] }), NOW)).toBe(false);
    const longAgo = new Date(NOW - 3 * 60 * 1000).toISOString();
    expect(awaitsDecisionRun(work({ plans: [plan(1, "REJECTED", { decidedAt: longAgo })] }), NOW)).toBe(false);
  });
});

describe("reviewSentMessageKey", () => {
  test("names a queued FIX run, or a review that waits for the open run (202)", () => {
    expect(reviewSentMessageKey({ fixPending: false, run: run({ kind: "FIX", state: "QUEUED" }), commentCount: 2 })).toBe(
      "messages.reviewSent",
    );
    expect(reviewSentMessageKey({ fixPending: true, run: null, commentCount: 2 })).toBe("messages.reviewPending");
  });
});

describe("agentWorkErrorMessage", () => {
  const refusal = (status: number, code: string) => new ApiError("Refused", { status, code });

  test.each([
    ["an agent caller", refusal(403, "AGT_SEC_002"), "decide", { agentKey: "agents.refusals.actionRefused" }],
    ["a reader who is not an approver", refusal(403, "GEN_SEC_003"), "decide", { key: "errors.notApprover" }],
    ["an organization role below MEMBER", refusal(403, "GEN_SEC_003"), "start", { key: "errors.organizationRoleRefused" }],
    ["a board role below MEMBER", refusal(403, "KAZ_SEC_002"), "decide", { key: "errors.boardRoleRefused" }],
    ["a reader who is not on the board", refusal(404, "KAZ_NOT_002"), "load", { key: "errors.notBoardMember" }],
    ["a plan version the ticket does not have", refusal(404, "KAZ_NOT_033"), "decide", { key: "errors.planNotFound" }],
    ["a decision on an older version", refusal(409, "KAZ_STA_039"), "decide", { key: "errors.planNotLatest" }],
    ["a rejection without a comment", refusal(422, "KAZ_VAL_081"), "decide", { key: "errors.commentRequired" }],
    ["a start outside TODO", refusal(409, "KAZ_STA_040"), "start", { key: "errors.ticketNotTodo" }],
    ["a start after an approved plan", refusal(409, "KAZ_STA_041"), "start", { key: "errors.planApproved" }],
    ["an open run on start", refusal(409, "KAZ_STA_021"), "start", { key: "errors.runOpen" }],
    ["an agent that cannot start", refusal(422, "KAZ_VAL_085"), "start", { key: "errors.agentNotStartable" }],
    ["the plan run cap", refusal(429, "GEN_API_004"), "start", { key: "errors.tooManyRequests" }],
    ["a held run moved again", refusal(409, "KAZ_STA_037"), "retry", { key: "errors.heldAgain" }],
    ["a retry whose fix run was held while it waited", refusal(409, "KAZ_STA_047"), "retry", { key: "errors.heldDuringRetry" }],
    ["a cancel of an ended run", refusal(409, "KAZ_STA_024"), "cancel", { key: "errors.runNotRunning" }],
    ["a send without an open pull request", refusal(404, "KAZ_NOT_030"), "sendReview", { key: "errors.noPullRequest" }],
    ["a send without a GitHub connection", refusal(404, "KAZ_NOT_016"), "sendReview", { key: "errors.githubNotConnected" }],
    ["a send on a done ticket", refusal(409, "KAZ_STA_044"), "sendReview", { key: "errors.ticketDone" }],
    ["a send after the fix runs are used", refusal(409, "KAZ_STA_042"), "sendReview", { key: "errors.fixCapReached" }],
    ["a send to an agent that cannot be fired", refusal(409, "KAZ_STA_036"), "sendReview", { key: "errors.notFireable" }],
    ["a comment that no longer counts", refusal(422, "KAZ_VAL_082"), "sendReview", { key: "errors.commentsNotCounting" }],
    ["a send that names another held head", refusal(409, "KAZ_STA_045"), "sendReview", { key: "errors.heldOnOtherHead" }],
    ["a send while another send queued a fix run", refusal(409, "KAZ_STA_046"), "sendReview", { key: "errors.reviewSentMeanwhile" }],
  ] as const)("names %s", (_name, error, action, expected) => {
    expect(agentWorkErrorMessage(error, action)).toEqual(expected);
  });

  test("leaves an unknown failure to the server's message, whatever its status", () => {
    expect(agentWorkErrorMessage(refusal(500, "GEN_INT_001"), "load")).toBeNull();
    expect(agentWorkErrorMessage(refusal(404, "KAZ_NOT_004"), "sendReview")).toBeNull();
    expect(agentWorkErrorMessage(refusal(409, "KAZ_STA_099"), "start")).toBeNull();
    expect(agentWorkErrorMessage(new Error("network"), "load")).toBeNull();
  });

  test("has words in every language for every refusal it names", () => {
    const names = Object.keys(AGENT_WORK_ERROR_CODES).filter((name) => name !== "agentRefused");
    for (const errors of [en.agentWork.errors, nl.agentWork.errors, tr.agentWork.errors]) {
      expect(Object.keys(errors).sort()).toEqual([...names, "notApprover"].sort());
    }
  });
});
