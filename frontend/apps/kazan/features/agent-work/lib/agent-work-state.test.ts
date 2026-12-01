import { describe, expect, test } from "bun:test";
import { ApiError } from "@oba/shared/api/axios";
import { agentPlanDecisionFormSchema, type AgentPlanResponse, type AgentRunResponse, type AgentWorkResponse } from "../schemas";
import { agentWorkErrorMessage } from "./agent-work-errors";
import {
  agentConfigCommentsFirst,
  canRetry,
  decidablePlan,
  planRunsInWindow,
  startBlock,
} from "./agent-work-state";

const NOW = Date.parse("2026-12-01T12:00:00Z");
const HOUR = 60 * 60 * 1000;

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

function plan(versionNumber: number, state: AgentPlanResponse["state"]): AgentPlanResponse {
  return {
    id: `plan-${versionNumber}`,
    versionNumber,
    sha256: "0".repeat(64),
    state,
    repositoryFullName: "acme/api",
    content: "Plan",
    fileScope: [],
    createdAt: new Date(NOW).toISOString(),
  };
}

function work(overrides: Partial<AgentWorkResponse> = {}): AgentWorkResponse {
  return { runs: [], plans: [], pullRequest: null, reviewComments: [], callerCanDecide: true, ...overrides };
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

  test("refuses a ticket with an approved plan", () => {
    expect(startBlock(work({ plans: [plan(1, "APPROVED")] }), "TODO", NOW)).toBe("planApproved");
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

describe("agentWorkErrorMessage", () => {
  test.each([
    ["an agent caller", new ApiError("Forbidden", { status: 403, code: "AGT_SEC_002" }), "decide", { agentKey: "agents.refusals.actionRefused" }],
    ["a reader who is not an approver", new ApiError("Forbidden", { status: 403, code: "GEN_SEC_003" }), "decide", { key: "errors.notApprover" }],
    ["a role refusal elsewhere", new ApiError("Forbidden", { status: 403, code: "GEN_SEC_003" }), "start", { key: "errors.roleRefused" }],
    ["a decision on an older version", new ApiError("Conflict", { status: 409, code: "KAZ_STA_099" }), "decide", { key: "errors.planNotLatest" }],
    ["an open run on start", new ApiError("Conflict", { status: 409, code: "KAZ_STA_021" }), "start", { key: "errors.runOpen" }],
    ["another start conflict", new ApiError("Conflict", { status: 409, code: "KAZ_STA_099" }), "start", { key: "errors.startConflict" }],
    ["the plan run cap", new ApiError("Too many", { status: 429, code: "GEN_API_004" }), "start", { key: "errors.tooManyRequests" }],
    ["a held run moved again", new ApiError("Conflict", { status: 409, code: "KAZ_STA_037" }), "retry", { key: "errors.heldAgain" }],
    ["a cancel of an ended run", new ApiError("Conflict", { status: 409, code: "KAZ_STA_024" }), "cancel", { key: "errors.runNotRunning" }],
  ] as const)("names %s", (_name, error, action, expected) => {
    expect(agentWorkErrorMessage(error, action)).toEqual(expected);
  });

  test("leaves an unknown failure to the server's message", () => {
    expect(agentWorkErrorMessage(new ApiError("Down", { status: 500, code: "GEN_INT_001" }), "load")).toBeNull();
    expect(agentWorkErrorMessage(new Error("network"), "load")).toBeNull();
  });
});
