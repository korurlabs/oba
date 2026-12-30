import { describe, expect, test } from "bun:test";
import { createTranslator, type Messages } from "next-intl";

import { SkillsApiError } from "@/lib/api/errors";
import en from "@/locales/en.json";

import {
  AGENT_RUN_ERROR_CODES,
  type AgentPlanResponse,
  type AgentRunQueueResponse,
  type AgentRunResponse,
  type AgentWorkResponse,
} from "../schemas";
import { agentRunErrorText } from "./agent-run-errors";
import {
  awaitsDecisionRun,
  canRetry,
  skillsPlanId,
  planRunsInWindow,
  queueReasonText,
  runSessionLink,
  safeHttpsUrl,
  startBlock,
  waitingPlan,
} from "./agent-run-state";

const NOW = Date.parse("2026-12-01T12:00:00Z");
const HOUR = 60 * 60 * 1000;

function run(overrides: Partial<AgentRunResponse> = {}): AgentRunResponse {
  return {
    id: "run-1",
    ticketId: "ticket-1",
    agentUserId: "agent-1",
    agentName: null,
    kind: "PLAN",
    state: "SUCCEEDED",
    planId: null,
    sessionUrl: null,
    skillsSessionId: null,
    waiting: false,
    failureReason: null,
    workflowPath: null,
    releaseNumber: null,
    createdAt: new Date(NOW - HOUR).toISOString(),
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
    startableAgents: [],
    ticketKey: "KZN-1",
    ...overrides,
  };
}

describe("skillsPlanId and waitingPlan", () => {
  /**
   * skillsPlanId takes the plan id of the newest version that names one, passing over a newer version
   * without one, and is null when no version names a plan.
   */
  test("the Skills plan is the one the newest version that names a plan belongs to", () => {
    const plans = [plan(1, null, { planId: "plan-old" }), plan(2, "OPEN", { planId: null })];
    expect(skillsPlanId(plans)).toBe("plan-old");
    expect(skillsPlanId([plan(1, "OPEN", { planId: null })])).toBeNull();
    expect(skillsPlanId([])).toBeNull();
  });

  /**
   * waitingPlan returns the newest version only while its review is OPEN, and nothing once it is
   * approved or sent back.
   */
  test("only the newest version waits, and only while its review is open", () => {
    expect(waitingPlan([plan(1, null), plan(2, "OPEN")])?.id).toBe("version-2");
    expect(waitingPlan([plan(2, null), plan(3, "CHANGES_REQUESTED")])).toBeUndefined();
    expect(waitingPlan([plan(1, "APPROVED")])).toBeUndefined();
  });
});

describe("startBlock", () => {
  /**
   * startBlock gives runOpen while a run is queued.
   */
  test("refuses while a run is open", () => {
    expect(startBlock(work({ runs: [run({ state: "QUEUED" })] }), NOW)).toBe("runOpen");
  });

  /**
   * startBlock gives planApproved for a ticket with an approved plan, also while a build runs,
   * because the server checks the approved plan before the open run.
   */
  test("refuses a ticket with an approved plan, before an open run as the server does", () => {
    expect(startBlock(work({ plans: [plan(1, "APPROVED")] }), NOW)).toBe("planApproved");
    const building = work({
      plans: [plan(1, "APPROVED")],
      runs: [run({ kind: "BUILD", state: "RUNNING" })],
    });
    expect(startBlock(building, NOW)).toBe("planApproved");
  });

  /**
   * startBlock gives capReached at three plan runs in the last 24 hours; a plan run older than 24
   * hours and a build run do not count.
   */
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
  /**
   * canRetry is true when the newest run ended FAILED, TIMED_OUT or CANCELLED, also after an older
   * success.
   */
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

  /**
   * canRetry is false when the newest run succeeded, and while a run is open even though another
   * run failed.
   */
  test("offers no Retry after a success or while a run is open", () => {
    expect(canRetry(work({ runs: [run({ state: "SUCCEEDED" })] }))).toBe(false);
    const runs = [run({ id: "a", state: "FAILED" }), run({ id: "b", state: "RUNNING" })];
    expect(canRetry(work({ runs }))).toBe(false);
  });
});

describe("awaitsDecisionRun", () => {
  const decidedAt = new Date(NOW - 30 * 1000).toISOString();

  /**
   * awaitsDecisionRun is true within the wait window after an approval or a request for changes,
   * while no run was created since.
   */
  test("waits for the run an approval or a request for changes queues", () => {
    expect(awaitsDecisionRun(work({ plans: [plan(1, "APPROVED", { decidedAt })] }), NOW)).toBe(
      true
    );
    expect(
      awaitsDecisionRun(work({ plans: [plan(1, "CHANGES_REQUESTED", { decidedAt })] }), NOW)
    ).toBe(true);
  });

  /**
   * awaitsDecisionRun is false once a run was created after the decision, and while a run is open.
   */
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

  /**
   * awaitsDecisionRun is false for a version without a decision, and once the decision is older
   * than the wait window.
   */
  test("does not wait for an undecided version or after the wait window", () => {
    expect(awaitsDecisionRun(work({ plans: [plan(1, "OPEN")] }), NOW)).toBe(false);
    const longAgo = new Date(NOW - 3 * 60 * 1000).toISOString();
    expect(
      awaitsDecisionRun(
        work({ plans: [plan(1, "CHANGES_REQUESTED", { decidedAt: longAgo })] }),
        NOW
      )
    ).toBe(false);
  });
});

describe("safeHttpsUrl", () => {
  /**
   * safeHttpsUrl keeps an https URL and gives null for http, `javascript:`, null and undefined.
   */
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

  /**
   * runSessionLink opens the Skills session page, inside Skills, once the run has a Skills session id,
   * also when a web session exists.
   */
  test("opens the Skills session page once Skills recorded the run's session", () => {
    expect(
      runSessionLink(run({ sessionUrl: WEB_SESSION, skillsSessionId: CLAUDE_SESSION_ID }))
    ).toEqual({ href: `/sessions/${CLAUDE_SESSION_ID}`, inSkills: true });
  });

  /**
   * runSessionLink encodes the session id, so a slash or a question mark in it stays inside one
   * path segment.
   */
  test("encodes the session id into the path", () => {
    expect(runSessionLink(run({ skillsSessionId: "a/b?c" }))?.href).toBe("/sessions/a%2Fb%3Fc");
  });

  /**
   * runSessionLink opens the https web session while the Skills session id is null or missing.
   */
  test("opens the session on the web until Skills recorded it", () => {
    expect(runSessionLink(run({ sessionUrl: WEB_SESSION, skillsSessionId: null }))).toEqual({
      href: WEB_SESSION,
      inSkills: false,
    });
    expect(runSessionLink(run({ sessionUrl: WEB_SESSION, skillsSessionId: undefined }))).toEqual({
      href: WEB_SESSION,
      inSkills: false,
    });
  });

  /**
   * runSessionLink gives null without a Skills session id and without an https web session.
   */
  test("gives no link without a recording or an https session", () => {
    expect(runSessionLink(run())).toBeNull();
    expect(runSessionLink(run({ sessionUrl: "javascript:alert(1)" }))).toBeNull();
  });
});

describe("queueReasonText", () => {
  // The real English messages, typed as the app's provider types them, so each
  // sentence is checked as a reader sees it.
  const messages: Messages = en;
  const t = createTranslator({ locale: "en", messages, namespace: "agentRuns.queue" });

  function queue(overrides: Partial<AgentRunQueueResponse> = {}): AgentRunQueueResponse {
    return {
      fireStatus: null,
      fireCount: 0,
      waitingForTicketId: null,
      waitingForTicketKey: null,
      ...overrides,
    };
  }

  /**
   * queueReasonText names the ticket a build is held for by its key, ahead of any fire status.
   */
  test("names the ticket a build is held for", () => {
    expect(
      queueReasonText(
        t,
        queue({ waitingForTicketId: "ticket-2", waitingForTicketKey: "KZN-2", fireStatus: "FIRED" })
      )
    ).toBe("Held for KZN-2, which changes the same files.");
  });

  /**
   * queueReasonText says the build is held for another ticket when that ticket has no key left.
   */
  test("says the build is held for another ticket without its key", () => {
    expect(queueReasonText(t, queue({ waitingForTicketId: "ticket-2" }))).toBe(
      "Held for another ticket that changes the same files."
    );
  });

  /**
   * queueReasonText reads each fire status as its own sentence, ahead of the fire count.
   */
  test.each([
    ["FIRED", "Fired; its session has not started yet."],
    ["RATE_LIMITED", "Rate-limited by the routine; fired again after a wait."],
    ["FAILED", "The last fire failed; fired again after a wait."],
    ["UNAUTHORIZED", "The routine refused the fire."],
  ] as const)("reads the fire status %s", (fireStatus, text) => {
    expect(queueReasonText(t, queue({ fireStatus, fireCount: 2 }))).toBe(text);
  });

  /**
   * queueReasonText counts the fires while the latest one has no answer yet.
   */
  test("counts the fires while the next one is pending", () => {
    expect(queueReasonText(t, queue({ fireCount: 3 }))).toBe(
      "Fired 3 times so far; the next fire is pending."
    );
  });

  /**
   * queueReasonText uses the singular for a single fire.
   */
  test("says once for a single fire", () => {
    expect(queueReasonText(t, queue({ fireCount: 1 }))).toBe(
      "Fired once so far; the next fire is pending."
    );
  });

  /**
   * queueReasonText says the run was not fired yet without a hold, a status or a fire.
   */
  test("says the run was not fired yet", () => {
    expect(queueReasonText(t, queue())).toBe(
      "Not fired yet: its agent may be at its limit of open runs or fires."
    );
  });
});

describe("agentRunErrorText", () => {
  const refusal = (status: number, code: string) => new SkillsApiError("Refused", status, code);
  // The real English messages, as in queueReasonText, so each refusal is
  // checked as a reader sees it.
  const messages: Messages = en;
  const t = createTranslator({ locale: "en", messages, namespace: "agentRuns.errors" });
  const tApi = createTranslator({ locale: "en", messages, namespace: "apiErrors" });

  /**
   * agentRunErrorText turns each refusal the page knows, by its code, into the words that explain
   * it.
   */
  test.each([
    ["an agent caller", refusal(403, "AGT_SEC_002"), "only a person can"],
    [
      "a caller who is neither an admin or owner nor the agent's owner",
      refusal(403, "GEN_SEC_003"),
      "Only an admin or owner of the organization, or the agent's owner, may see or act on this agent work.",
    ],
    [
      "a ticket Skills does not know on the board",
      refusal(404, "SKL_AGW_039"),
      "The Skills app does not know this ticket on this board.",
    ],
    ["a start outside TODO", refusal(409, "SKL_AGW_031"), "not in TODO"],
    ["a start after an approved plan", refusal(409, "SKL_AGW_032"), "plan is approved"],
    ["an open run on start", refusal(409, "SKL_AGW_016"), "already has a queued or running"],
    ["an agent that cannot start", refusal(422, "SKL_AGW_011"), "not assigned to the ticket"],
    ["the plan run cap", refusal(429, "GEN_API_004"), "Too many agent runs"],
    ["nothing to retry", refusal(409, "SKL_AGW_023"), "no failed, timed-out or cancelled run"],
    ["a cancel of an ended run", refusal(409, "SKL_AGW_019"), "already ended"],
    ["a run that is gone", refusal(404, "SKL_AGW_012"), "no longer exists"],
  ] as const)("names %s", (_name, error, words) => {
    expect(agentRunErrorText(t, tApi, error)).toContain(words);
  });

  /**
   * Every code in AGENT_RUN_ERROR_CODES has words of its own: none falls back to the server's
   * message, and no two codes share words.
   */
  test("every code it reacts to has its own words", () => {
    const texts = Object.values(AGENT_RUN_ERROR_CODES).map((code: string) =>
      agentRunErrorText(t, tApi, new SkillsApiError("Refused", 409, code))
    );
    expect(texts).not.toContain("Refused");
    expect(new Set(texts).size).toBe(texts.length);
  });

  /**
   * A code the page does not know, or no code at all, falls back to the server's message, whatever
   * the status.
   */
  test("leaves an unknown refusal to the server's message, whatever its status", () => {
    expect(agentRunErrorText(t, tApi, refusal(500, "GEN_INT_001"))).toBe("Refused");
    expect(agentRunErrorText(t, tApi, refusal(409, "SKL_AGW_099"))).toBe("Refused");
    expect(agentRunErrorText(t, tApi, new SkillsApiError("Boom", 500, null))).toBe("Boom");
  });
});
