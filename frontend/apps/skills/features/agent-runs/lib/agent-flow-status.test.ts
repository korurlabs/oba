import { describe, expect, test } from "bun:test";

import type {
  AgentPlanResponse,
  AgentPullRequestResponse,
  AgentRunResponse,
  AgentWorkResponse,
} from "../schemas";
import {
  flowStatus,
  lastChangeAt,
  planVersionAnchor,
  runPlanVersion,
  runSpan,
  stepOfKind,
} from "./agent-flow-status";

const NOW = Date.parse("2026-12-01T12:00:00Z");
const MINUTE = 60 * 1000;
const HOUR = 60 * MINUTE;

function ago(ms: number): string {
  return new Date(NOW - ms).toISOString();
}

function run(overrides: Partial<AgentRunResponse> = {}): AgentRunResponse {
  return {
    id: "run-1",
    ticketId: "ticket-1",
    agentUserId: "agent-1",
    agentName: "Builder Bot",
    kind: "PLAN",
    state: "SUCCEEDED",
    planId: null,
    sessionUrl: null,
    skillsSessionId: null,
    waiting: false,
    failureReason: null,
    workflowPath: null,
    releaseNumber: null,
    createdAt: ago(HOUR),
    startedAt: null,
    deadlineAt: null,
    finishedAt: null,
    ...overrides,
  };
}

function plan(
  versionNumber: number,
  reviewState: AgentPlanResponse["reviewState"],
  overrides: Partial<AgentPlanResponse> = {}
): AgentPlanResponse {
  return {
    id: `version-${versionNumber}`,
    planId: "plan-1",
    versionNumber,
    sha256: "0".repeat(64),
    reviewState,
    repositoryFullName: "acme/api",
    content: "Plan",
    fileScope: [],
    createdAt: ago(50 * MINUTE),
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

function pullRequest(overrides: Partial<AgentPullRequestResponse> = {}): AgentPullRequestResponse {
  return {
    repositoryFullName: "acme/api",
    number: 7,
    url: "https://github.com/acme/api/pull/7",
    headBranch: "agent/kzn-1",
    headSha: null,
    authorLogin: null,
    state: "OPEN",
    ciState: "GREEN",
    fixRunsUsed: 0,
    maxFixRuns: 3,
    ...overrides,
  };
}

function work(overrides: Partial<AgentWorkResponse> = {}): AgentWorkResponse {
  return {
    runs: [],
    plans: [],
    pullRequest: null,
    startableAgents: [],
    ticketKey: "KZN-1",
    ...overrides,
  };
}

/** The step, tone and reason of the status, the parts a reader sees. */
function shown(value: AgentWorkResponse): [string, string, string] {
  const status = flowStatus(value, NOW);
  return [status.step, status.tone, status.reason];
}

describe("flowStatus", () => {
  test("a ticket without runs or plans has not started", () => {
    expect(shown(work())).toEqual(["plan", "waiting", "notStarted"]);
  });

  test("an open run speaks first: queued, working, or waiting for a person", () => {
    expect(shown(work({ runs: [run({ state: "QUEUED" })] }))).toEqual([
      "plan",
      "waiting",
      "queued",
    ]);
    expect(shown(work({ runs: [run({ kind: "BUILD", state: "RUNNING" })] }))).toEqual([
      "build",
      "working",
      "running",
    ]);
    expect(
      shown(work({ runs: [run({ kind: "CI_FIX", state: "RUNNING", waiting: true })] }))
    ).toEqual(["pullRequestReview", "needsPerson", "runWaiting"]);
  });

  test("names the open run it speaks of", () => {
    const open = run({ id: "run-open", state: "RUNNING" });
    expect(flowStatus(work({ runs: [run(), open] }), NOW).run?.id).toBe("run-open");
  });

  test.each([
    ["FAILED", "runFailed"],
    ["TIMED_OUT", "runTimedOut"],
    ["CANCELLED", "runCancelled"],
  ] as const)("a newest run that ended %s stops the flow at its step", (state, reason) => {
    const ended = run({ kind: "BUILD", state, createdAt: ago(10 * MINUTE) });
    const status = flowStatus(work({ runs: [run(), ended] }), NOW);
    expect([status.step, status.tone, status.reason]).toEqual(["build", "stopped", reason]);
    expect(status.run?.id).toBe(ended.id);
  });

  test("a plan decision after a failed run moves the ticket on", () => {
    const value = work({
      runs: [run({ state: "FAILED", createdAt: ago(2 * HOUR) })],
      plans: [plan(1, "APPROVED", { decidedAt: ago(HOUR) })],
    });
    expect(shown(value)).toEqual(["build", "needsPerson", "planApproved"]);
  });

  test("a plan run that submitted its plan and then timed out leaves the plan in review", () => {
    const value = work({
      runs: [run({ state: "TIMED_OUT", createdAt: ago(HOUR) })],
      plans: [plan(1, "OPEN", { createdAt: ago(50 * MINUTE) })],
    });
    expect(shown(value)).toEqual(["planReview", "waiting", "planReview"]);
    expect(flowStatus(value, NOW).run).toBeNull();
  });

  test("a plan from before a failed build run does not hide the stop", () => {
    const value = work({
      runs: [run({ kind: "BUILD", state: "FAILED", createdAt: ago(30 * MINUTE) })],
      plans: [plan(1, "APPROVED", { createdAt: ago(2 * HOUR), decidedAt: ago(HOUR) })],
    });
    expect(shown(value)).toEqual(["build", "stopped", "runFailed"]);
  });

  test("the moment after a decision reads as the next run being queued", () => {
    const value = work({
      runs: [run({ createdAt: ago(HOUR) })],
      plans: [plan(1, "APPROVED", { decidedAt: ago(MINUTE) })],
    });
    expect(shown(value)).toEqual(["build", "working", "decisionRun"]);
  });

  test.each([
    ["OPEN", "planReview", "waiting", "planReview"],
    ["CHANGES_REQUESTED", "plan", "needsPerson", "changesRequested"],
    ["APPROVED", "build", "needsPerson", "planApproved"],
    ["CLOSED", "plan", "stopped", "planClosed"],
  ] as const)("after a plan run, a %s plan decides the step", (state, step, tone, reason) => {
    const value = work({
      runs: [run()],
      plans: [plan(1, null), plan(2, state, { decidedAt: state === "OPEN" ? null : ago(HOUR) })],
    });
    expect(shown(value)).toEqual([step, tone, reason]);
    expect(flowStatus(value, NOW).version).toBe(2);
  });

  test("changes requested at the plan run cap says so", () => {
    const value = work({
      runs: [1, 2, 3].map((index: number) =>
        run({ id: `run-${index}`, createdAt: ago(index * HOUR) })
      ),
      plans: [plan(3, "CHANGES_REQUESTED", { decidedAt: ago(30 * MINUTE) })],
    });
    expect(shown(value)[2]).toBe("changesRequestedCap");
  });

  test("a pull request from an earlier round does not speak after a new plan run", () => {
    const value = work({
      runs: [run({ kind: "BUILD", createdAt: ago(3 * HOUR) }), run({ id: "run-2" })],
      plans: [plan(2, "OPEN")],
      pullRequest: pullRequest({ state: "CLOSED" }),
    });
    expect(shown(value)).toEqual(["planReview", "waiting", "planReview"]);
  });

  test("after a build or fix run, the pull request decides the step", () => {
    const after = (pr: AgentPullRequestResponse | null) =>
      shown(work({ runs: [run({ kind: "FIX" })], pullRequest: pr }));
    expect(after(null)).toEqual(["build", "needsPerson", "noPullRequest"]);
    expect(after(pullRequest({ state: "CLOSED" }))).toEqual([
      "pullRequestReview",
      "stopped",
      "pullRequestClosed",
    ]);
    expect(after(pullRequest({ fixRunsUsed: 3, ciState: "RED" }))).toEqual([
      "pullRequestReview",
      "needsPerson",
      "pushLimit",
    ]);
    expect(after(pullRequest({ ciState: "RED" }))[2]).toBe("checksFailed");
    expect(after(pullRequest({ ciState: "PENDING" }))[2]).toBe("checksRunning");
    expect(after(pullRequest({ ciState: "NONE" }))[2]).toBe("pullRequestReview");
  });

  test("a merged pull request is done, whatever ran before it", () => {
    const value = work({
      runs: [run({ kind: "CI_FIX", state: "FAILED" })],
      pullRequest: pullRequest({ state: "MERGED" }),
    });
    expect(shown(value)).toEqual(["merged", "done", "merged"]);
  });
});

describe("flow helpers", () => {
  test("stepOfKind puts fix runs in the pull request review", () => {
    expect(stepOfKind("PLAN")).toBe("plan");
    expect(stepOfKind("BUILD")).toBe("build");
    expect(stepOfKind("FIX")).toBe("pullRequestReview");
    expect(stepOfKind("CI_FIX")).toBe("pullRequestReview");
  });

  test("lastChangeAt takes the latest run or plan moment", () => {
    expect(lastChangeAt(work())).toBeNull();
    const value = work({
      runs: [run({ createdAt: ago(3 * HOUR), finishedAt: ago(2 * HOUR) })],
      plans: [plan(1, "APPROVED", { decidedAt: ago(HOUR) })],
    });
    expect(lastChangeAt(value)).toBe(ago(HOUR));
  });

  test("runSpan covers a finished run, a running run up to now, and nothing before the start", () => {
    expect(runSpan(run({ startedAt: ago(HOUR), finishedAt: ago(30 * MINUTE) }), NOW)).toEqual({
      from: ago(HOUR),
      to: ago(30 * MINUTE),
      running: false,
    });
    expect(runSpan(run({ state: "RUNNING", startedAt: ago(HOUR) }), NOW)).toEqual({
      from: ago(HOUR),
      to: ago(0),
      running: true,
    });
    expect(runSpan(run({ state: "QUEUED" }), NOW)).toBeNull();
    expect(runSpan(run({ state: "CANCELLED", startedAt: ago(HOUR) }), NOW)).toBeNull();
  });

  test("runPlanVersion finds the version a build works from", () => {
    const plans = [plan(1, null), plan(2, "APPROVED")];
    expect(runPlanVersion(run({ planId: "version-2" }), plans)?.versionNumber).toBe(2);
    expect(runPlanVersion(run({ planId: "version-9" }), plans)).toBeUndefined();
    expect(runPlanVersion(run(), plans)).toBeUndefined();
    expect(planVersionAnchor(2)).toBe("plan-version-2");
  });
});
