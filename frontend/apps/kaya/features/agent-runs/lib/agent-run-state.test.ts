import { describe, expect, test } from "bun:test";

import { KayaApiError } from "@/lib/api/errors";

import {
  AGENT_RUN_ERROR_CODES,
  agentReviewSendRequestSchema,
  type AgentPlanResponse,
  type AgentRunResponse,
  type AgentWorkResponse,
} from "../schemas";
import { agentRunErrorText } from "./agent-run-errors";
import {
  agentConfigCommentsFirst,
  awaitsDecisionRun,
  canRetry,
  kayaPlanId,
  planRunsInWindow,
  reviewCommentKey,
  reviewSendRequest,
  reviewSentText,
  runSessionLink,
  safeHttpsUrl,
  startBlock,
  waitingPlan,
} from "./agent-run-state";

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
    kayaSessionId: null,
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
  overrides: Partial<AgentPlanResponse> = {}
): AgentPlanResponse {
  return {
    id: `version-${versionNumber}`,
    planId: "plan-1",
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
    reviewCommentsUnavailable: false,
    ...overrides,
  };
}

describe("kayaPlanId and waitingPlan", () => {
  test("the Kaya plan is the one the newest version that names a plan belongs to", () => {
    const plans = [
      plan(1, "REJECTED", { planId: "plan-old" }),
      plan(2, "PROPOSED", { planId: null }),
    ];
    expect(kayaPlanId(plans)).toBe("plan-old");
    expect(kayaPlanId([plan(1, "PROPOSED", { planId: null })])).toBeNull();
    expect(kayaPlanId([])).toBeNull();
  });

  test("only the newest version waits, and only while it is PROPOSED", () => {
    expect(waitingPlan([plan(1, "REJECTED"), plan(2, "PROPOSED")])?.id).toBe("version-2");
    expect(waitingPlan([plan(2, "PROPOSED"), plan(3, "SUPERSEDED")])).toBeUndefined();
    expect(waitingPlan([plan(1, "APPROVED")])).toBeUndefined();
  });
});

describe("startBlock", () => {
  test("refuses while a run is open", () => {
    expect(startBlock(work({ runs: [run({ state: "QUEUED" })] }), NOW)).toBe("runOpen");
  });

  test("refuses a ticket with an approved plan, before an open run as the server does", () => {
    expect(startBlock(work({ plans: [plan(1, "APPROVED")] }), NOW)).toBe("planApproved");
    const building = work({
      plans: [plan(1, "APPROVED")],
      runs: [run({ kind: "BUILD", state: "RUNNING" })],
    });
    expect(startBlock(building, NOW)).toBe("planApproved");
  });

  test("refuses at three plan runs in 24 hours and counts only plan runs in the window", () => {
    const recent = [run({ id: "a" }), run({ id: "b" }), run({ id: "c" })];
    expect(startBlock(work({ runs: recent }), NOW)).toBe("capReached");
    const old = [
      run({ id: "a" }),
      run({ id: "b" }),
      run({ id: "c", createdAt: new Date(NOW - 25 * HOUR).toISOString() }),
    ];
    expect(planRunsInWindow([...old, run({ id: "d", kind: "BUILD" })], NOW)).toBe(2);
    expect(startBlock(work({ runs: old }), NOW)).toBeNull();
  });
});

describe("canRetry", () => {
  test.each(["FAILED", "TIMED_OUT", "CANCELLED"] as const)(
    "offers Retry when the newest run is %s",
    (state) => {
      const runs = [
        run({ id: "old", state: "SUCCEEDED" }),
        run({ id: "new", state, createdAt: new Date(NOW).toISOString() }),
      ];
      expect(canRetry(work({ runs }))).toBe(true);
    }
  );

  test("offers no Retry after a success or while a run is open", () => {
    expect(canRetry(work({ runs: [run({ state: "SUCCEEDED" })] }))).toBe(false);
    const runs = [run({ id: "a", state: "FAILED" }), run({ id: "b", state: "RUNNING" })];
    expect(canRetry(work({ runs }))).toBe(false);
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
      [
        comment(1, "src/a.ts"),
        comment(2, "AGENTS.md"),
        comment(3, null),
        comment(4, "agents/x.md"),
      ],
      new Set(["AGENTS.md", "agents/x.md"])
    );
    expect(ordered.map((entry) => entry.id)).toEqual([2, 4, 1, 3]);
  });
});

describe("reviewCommentKey", () => {
  test("names a comment by its kind and id, so the same id under another kind is another comment", () => {
    expect(reviewCommentKey({ kind: "REVIEW", id: 7 })).not.toBe(
      reviewCommentKey({ kind: "ISSUE_COMMENT", id: 7 })
    );
    expect(reviewCommentKey({ kind: "REVIEW_COMMENT", id: 7 })).toBe(
      reviewCommentKey({ kind: "REVIEW_COMMENT", id: 7 })
    );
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
    expect(
      reviewSendRequest(chosen, { heldRunKind: "CI_FIX", heldHeadSha: null }).heldHeadSha
    ).toBeNull();
    expect(
      reviewSendRequest(chosen, { heldRunKind: null, heldHeadSha: HEAD_SHA }).heldHeadSha
    ).toBeNull();
    const nothingHeld = reviewSendRequest(chosen, { heldRunKind: null, heldHeadSha: null });
    expect(agentReviewSendRequestSchema.safeParse(nothingHeld).success).toBe(true);
  });
});

describe("awaitsDecisionRun", () => {
  const decidedAt = new Date(NOW - 30 * 1000).toISOString();

  test("waits for the run an approval or a request for changes queues", () => {
    expect(awaitsDecisionRun(work({ plans: [plan(1, "APPROVED", { decidedAt })] }), NOW)).toBe(
      true
    );
    expect(awaitsDecisionRun(work({ plans: [plan(1, "REJECTED", { decidedAt })] }), NOW)).toBe(
      true
    );
  });

  test("stops once a run was created after the decision or a run is open", () => {
    const queued = run({
      kind: "BUILD",
      state: "SUCCEEDED",
      createdAt: new Date(NOW - 20 * 1000).toISOString(),
    });
    const approved = [plan(1, "APPROVED", { decidedAt })];
    expect(awaitsDecisionRun(work({ plans: approved, runs: [queued] }), NOW)).toBe(false);
    expect(
      awaitsDecisionRun(work({ plans: approved, runs: [run({ state: "RUNNING" })] }), NOW)
    ).toBe(false);
  });

  test("does not wait for an undecided version or after the wait window", () => {
    expect(awaitsDecisionRun(work({ plans: [plan(1, "PROPOSED")] }), NOW)).toBe(false);
    const longAgo = new Date(NOW - 3 * 60 * 1000).toISOString();
    expect(
      awaitsDecisionRun(work({ plans: [plan(1, "REJECTED", { decidedAt: longAgo })] }), NOW)
    ).toBe(false);
  });
});

describe("reviewSentText", () => {
  test("names a queued FIX run, or a review that waits for the open run (202)", () => {
    const queued = {
      fixPending: false,
      run: run({ kind: "FIX", state: "QUEUED" }),
      commentCount: 2,
    };
    expect(reviewSentText(queued)).toBe("Review sent to the agent.");
    expect(reviewSentText({ fixPending: true, run: null, commentCount: 2 })).toBe(
      "Review sent. The agent fixes it when the current run ends."
    );
  });
});

describe("safeHttpsUrl", () => {
  test("opens only an https link", () => {
    expect(safeHttpsUrl("https://claude.ai/code/session_1")).toBe(
      "https://claude.ai/code/session_1"
    );
    expect(safeHttpsUrl("http://example.com")).toBeNull();
    expect(safeHttpsUrl("javascript:alert(1)")).toBeNull();
    expect(safeHttpsUrl(null)).toBeNull();
    expect(safeHttpsUrl(undefined)).toBeNull();
  });
});

describe("runSessionLink", () => {
  const WEB_SESSION = "https://claude.ai/code/session_1";
  const CLAUDE_SESSION_ID = "3f1c2a9e-1b7d-4c55-9f0a-2d7e8c1b4a60";

  test("opens the Kaya session page once Kaya recorded the run's session", () => {
    expect(
      runSessionLink(run({ sessionUrl: WEB_SESSION, kayaSessionId: CLAUDE_SESSION_ID }))
    ).toEqual({ href: `/sessions/${CLAUDE_SESSION_ID}`, inKaya: true });
  });

  test("encodes the session id into the path", () => {
    expect(runSessionLink(run({ kayaSessionId: "a/b?c" }))?.href).toBe("/sessions/a%2Fb%3Fc");
  });

  test("opens the session on the web until Kaya recorded it", () => {
    expect(runSessionLink(run({ sessionUrl: WEB_SESSION, kayaSessionId: null }))).toEqual({
      href: WEB_SESSION,
      inKaya: false,
    });
    expect(runSessionLink(run({ sessionUrl: WEB_SESSION, kayaSessionId: undefined }))).toEqual({
      href: WEB_SESSION,
      inKaya: false,
    });
  });

  test("gives no link without a recording or an https session", () => {
    expect(runSessionLink(run())).toBeNull();
    expect(runSessionLink(run({ sessionUrl: "javascript:alert(1)" }))).toBeNull();
  });
});

describe("agentRunErrorText", () => {
  const refusal = (status: number, code: string) => new KayaApiError("Refused", status, code);

  test.each([
    ["an agent caller", refusal(403, "AGT_SEC_002"), "only a person can"],
    [
      "an organization role below MEMBER",
      refusal(403, "GEN_SEC_003"),
      "Member role in the organization",
    ],
    ["a board role below MEMBER", refusal(403, "KAZ_SEC_002"), "Member role on the ticket's board"],
    [
      "a reader who is not on the board",
      refusal(404, "KAZ_NOT_002"),
      "not a member of the ticket's board",
    ],
    ["a missing board", refusal(404, "KAZ_NOT_001"), "board of this ticket does not exist"],
    ["a ticket that is not on the board", refusal(404, "KAZ_NOT_004"), "not on the board"],
    ["a start outside TODO", refusal(409, "KAY_AGW_031"), "not in TODO"],
    ["a start after an approved plan", refusal(409, "KAY_AGW_032"), "plan is approved"],
    ["an open run on start", refusal(409, "KAY_AGW_016"), "already has a queued or running"],
    ["an agent that cannot start", refusal(422, "KAY_AGW_011"), "not assigned to the ticket"],
    ["the plan run cap", refusal(429, "GEN_API_004"), "Too many agent runs"],
    ["nothing to retry", refusal(409, "KAY_AGW_023"), "no failed, timed-out or cancelled run"],
    ["a released hold", refusal(409, "KAY_AGW_027"), "No run is held"],
    [
      "a held run moved again",
      refusal(409, "KAY_AGW_029"),
      "new head that changes agent configuration",
    ],
    [
      "a retry whose fix run was held while it waited",
      refusal(409, "KAY_AGW_038"),
      "held while the retry waited",
    ],
    ["a cancel of an ended run", refusal(409, "KAY_AGW_019"), "already ended"],
    ["a run that is gone", refusal(404, "KAY_AGW_012"), "no longer exists"],
    ["a send without an open pull request", refusal(404, "KAY_AGW_014"), "no open pull request"],
    ["a send without a GitHub connection", refusal(404, "KAZ_NOT_016"), "GitHub is not connected"],
    ["a send on a done ticket", refusal(409, "KAY_AGW_035"), "ticket is done"],
    ["a send after the fix runs are used", refusal(409, "KAY_AGW_033"), "all its review fix runs"],
    [
      "a send to an agent that cannot be fired",
      refusal(409, "KAY_AGW_028"),
      "no active owner or no routine",
    ],
    [
      "a comment that no longer counts",
      refusal(422, "KAY_AGW_008"),
      "no longer count toward a fix",
    ],
    ["a send that names another held head", refusal(409, "KAY_AGW_036"), "held on another head"],
    [
      "a send while another send queued a fix run",
      refusal(409, "KAY_AGW_037"),
      "Another send queued a fix run",
    ],
  ] as const)("names %s", (_name, error, words) => {
    expect(agentRunErrorText(error)).toContain(words);
  });

  test("every code it reacts to has its own words", () => {
    const texts = Object.values(AGENT_RUN_ERROR_CODES).map((code: string) =>
      agentRunErrorText(new KayaApiError("Refused", 409, code))
    );
    expect(texts).not.toContain("Refused");
    expect(new Set(texts).size).toBe(texts.length);
  });

  test("leaves an unknown refusal to the server's message, whatever its status", () => {
    expect(agentRunErrorText(refusal(500, "GEN_INT_001"))).toBe("Refused");
    expect(agentRunErrorText(refusal(409, "KAY_AGW_099"))).toBe("Refused");
    expect(agentRunErrorText(new KayaApiError("Boom", 500, null))).toBe("Boom");
  });
});
