import { afterAll, beforeEach, describe, expect, mock, test } from "bun:test";
import { NextIntlClientProvider } from "next-intl";
import type { ReactElement } from "react";
import { renderToStaticMarkup } from "react-dom/server";

import sharedMessages from "@oba/shared/locales/en";
import appMessages from "@/locales/en.json";
import type { PlanFeedbackResponse } from "@/features/plans/schemas";
import { SkillsApiError } from "@/lib/api/errors";
import type { ApiResponse } from "@/types/api";

import type {
  AgentPlanResponse,
  AgentPullRequestResponse,
  AgentRunResponse,
  AgentWorkResponse,
} from "../schemas";

// The agent work and the writes are stand-ins; the page, its rules and the
// error words are real.
const NOW = Date.parse("2026-12-01T12:00:00Z");
const HEAD_SHA = "0123456789abcdef0123456789abcdef01234567";

type WriteState = {
  isPending: boolean;
  isError: boolean;
  error: Error | null;
  variables: unknown;
  mutate: (variables?: unknown, options?: unknown) => void;
  reset: () => void;
};

let workState: {
  data: ApiResponse<AgentWorkResponse> | undefined;
  error: Error | null;
  dataUpdatedAt: number;
  refetch: () => Promise<unknown>;
};
let writes: Record<"start" | "retry" | "cancel", WriteState>;

function idle(): WriteState {
  return {
    isPending: false,
    isError: false,
    error: null,
    variables: undefined,
    mutate: () => undefined,
    reset: () => undefined,
  };
}

// Copies, not the namespaces: mock.module rewrites a loaded module in place, so the
// afterAll restore would otherwise put the mocks back for the files that run later.
const actualHooks = { ...(await import("../hooks/use-agent-runs")) };
const actualPlans = { ...(await import("@/features/plans/hooks/use-plans")) };
const actualIdentity = { ...(await import("@/lib/identity/identity-context")) };
const actualProviders = { ...(await import("@oba/shared/providers")) };

/** The ticket's plan in Plans, read for the feedback on each version. */
let planState: {
  data: { data: { feedback: PlanFeedbackResponse[] } } | undefined;
  error: Error | null;
};

mock.module("../hooks/use-agent-runs", () => ({
  ...actualHooks,
  useAgentWork: () => workState,
  useStartAgentRun: () => writes.start,
  useRetryAgentRun: () => writes.retry,
  useCancelAgentRun: () => writes.cancel,
}));

mock.module("@/features/plans/hooks/use-plans", () => ({
  ...actualPlans,
  usePlan: () => planState,
  useWithdrawFeedback: () => idle(),
}));
mock.module("@/lib/identity/identity-context", () => ({
  ...actualIdentity,
  useIdentity: () => ({ me: { id: "user-me" }, organization: { organizationId: "org-1" } }),
}));
mock.module("@oba/shared/providers", () => ({
  ...actualProviders,
  useRuntimeConfig: () => ({ appUrls: { kazan: "https://kazan.test" } }),
}));

afterAll(() => {
  mock.module("../hooks/use-agent-runs", () => actualHooks);
  mock.module("@/features/plans/hooks/use-plans", () => actualPlans);
  mock.module("@/lib/identity/identity-context", () => actualIdentity);
  mock.module("@oba/shared/providers", () => actualProviders);
});

const { TicketRuns } = await import("./ticket-runs");

const messages = { ...sharedMessages, ...appMessages };

/** A static render inside the app's real English messages, as its provider gives them. */
function markup(node: ReactElement): string {
  return renderToStaticMarkup(
    <NextIntlClientProvider locale="en" messages={messages} timeZone="UTC">
      {node}
    </NextIntlClientProvider>
  );
}

/** Text as `renderToStaticMarkup` escapes it. */
function escaped(text: string): string {
  return text
    .replaceAll("&", "&amp;")
    .replaceAll("<", "&lt;")
    .replaceAll(">", "&gt;")
    .replaceAll('"', "&quot;")
    .replaceAll("'", "&#x27;");
}

/**
 * The markup of the section its heading `titleId` labels, so a check on one
 * section ignores the heading's link to Kazan.
 */
function section(html: string, titleId: string): string {
  const start = html.indexOf(`aria-labelledby="${titleId}"`);
  return html.slice(start, html.indexOf("</section>", start));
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
    workflowPath: ".agents/workflows/agent-run-plan.md",
    releaseNumber: null,
    createdAt: new Date(NOW - 60 * 60 * 1000).toISOString(),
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
    content: `Plan text v${versionNumber}`,
    fileScope: ["src/app.ts"],
    createdAt: new Date(NOW).toISOString(),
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
    headBranch: "agent/ticket-1",
    headSha: HEAD_SHA,
    authorLogin: "agent-bot",
    state: "OPEN",
    ciState: "GREEN",
    fixRunsUsed: 0,
    maxFixRuns: 10,
    ...overrides,
  };
}

function render(work: Partial<AgentWorkResponse>): string {
  workState.data = {
    success: true,
    data: {
      runs: [],
      plans: [],
      pullRequest: null,
      startableAgents: [{ id: "agent-1", name: "Builder Bot" }],
      ticketKey: "KZN-1",
      ...work,
    },
  };
  return markup(<TicketRuns boardId="board-1" ticketId="ticket-1" />);
}

beforeEach(() => {
  workState = {
    data: undefined,
    error: null,
    dataUpdatedAt: NOW,
    refetch: () => Promise.resolve(),
  };
  writes = { start: idle(), retry: idle(), cancel: idle() };
  planState = { data: undefined, error: null };
});

describe("TicketRuns", () => {
  /**
   * A read refused with a code that a reload cannot change, an unknown ticket or a reader who may
   * not see the ticket's agent work, shows the "cannot be shown" title with the words for that
   * code.
   */
  test.each([
    [
      "a ticket Skills does not know on the board",
      new SkillsApiError("Ticket not found.", 404, "SKL_AGW_039"),
      "The Skills app does not know this ticket on this board.",
    ],
    [
      "a reader who is neither an admin or owner nor the owner of the ticket's agents",
      new SkillsApiError("Forbidden", 403, "GEN_SEC_003", {
        requiredRole: "ADMIN",
        actualRole: "MEMBER",
      }),
      "Only an admin or owner of the organization, or the agent's owner, may see or act on this agent work.",
    ],
  ] as const)("shows a read refused for %s as runs that cannot be shown", (_name, error, words) => {
    workState.error = error;
    const html = markup(<TicketRuns boardId="board-1" ticketId="ticket-1" />);
    expect(html).toContain(escaped("This ticket's runs cannot be shown"));
    expect(html).toContain(escaped(words));
  });

  /**
   * Any other failed read, here a 500, shows the generic load error with the server's own message.
   */
  test("shows any other failed read with the server's message", () => {
    workState.error = new SkillsApiError("The server says no", 500, "GEN_INT_001");
    const html = markup(<TicketRuns boardId="board-1" ticketId="ticket-1" />);
    expect(html).toContain("Could not load the agent runs");
    expect(html).toContain("The server says no");
  });

  /**
   * Each run state shows its badge label, next to the run's kind and its agent's name. A plan run
   * that succeeded says it submitted a plan, so it does not read as a finished ticket.
   */
  test.each([
    ["QUEUED", "Queued"],
    ["RUNNING", "Running"],
    ["SUCCEEDED", "Plan submitted"],
    ["FAILED", "Failed"],
    ["TIMED_OUT", "Timed out"],
    ["CANCELLED", "Cancelled"],
  ] as const)("renders a %s run", (state, label) => {
    const html = render({ runs: [run({ state })] });
    expect(html).toContain(`>${label}<`);
    expect(html).toContain(">Plan<");
    expect(html).toContain("Builder Bot");
  });

  /**
   * Each review state of the newest version shows its badge, and the plan text shows.
   */
  test.each([
    ["OPEN", "Waiting for review"],
    ["APPROVED", "Approved"],
    ["CHANGES_REQUESTED", "Changes requested"],
  ] as const)("renders a %s plan version", (state, label) => {
    const html = render({ plans: [plan(1, state)] });
    expect(html).toContain(`>${label}<`);
    expect(html).toContain("Plan text v1");
  });

  /**
   * An older version without a review state shows no status badge, only its number, repository,
   * date and plan text.
   */
  test("renders an older plan version without a status badge", () => {
    const html = render({ plans: [plan(1, null), plan(2, "OPEN")] });
    const start = html.indexOf('id="plan-version-1"');
    const older = html.slice(start, html.indexOf("</article>", start));
    expect(older).toContain(">Plan v1<");
    expect(older).toContain("acme/api");
    expect(older).toContain(
      new Intl.DateTimeFormat(undefined, { dateStyle: "medium", timeStyle: "short" }).format(NOW)
    );
    expect(older).toContain("Plan text v1");
    expect(older).not.toContain('data-slot="badge"');
    expect(html).not.toContain("Superseded");
  });

  /**
   * While the newest version waits for review, the page links to the ticket's plan in Plans and
   * names that version.
   */
  test("links the newest waiting version to its review in Plans", () => {
    const html = render({ plans: [plan(1, null), plan(2, "OPEN")] });
    expect(html).toContain('href="/plans/plan-1"');
    expect(html).toContain("Review plan v2");
  });

  /**
   * Without a Skills plan id, the link falls back to the list of AGENT plans in Plans.
   */
  test("links to the agent plans when the server names no Skills plan", () => {
    const html = render({ plans: [plan(1, "APPROVED", { planId: null })] });
    expect(html).toContain('href="/plans?kind=AGENT&amp;reviewState=ALL"');
    expect(html).toContain("Open in Plans");
  });

  /**
   * Markup in an agent's plan is escaped, so it cannot add an element to the page.
   */
  test("renders an agent's plan as text, never as HTML", () => {
    const html = render({
      plans: [plan(1, "OPEN", { content: '<img src="x" onerror="alert(1)">' })],
    });
    expect(html).not.toContain("<img");
    expect(html).toContain("&lt;img");
  });

  /**
   * A version whose ticket changed after the plan run says so, and shows the title and description
   * that run read.
   */
  test("says when the ticket changed after the plan and shows what the plan used", () => {
    const html = render({
      plans: [
        plan(1, "OPEN", {
          ticketChanged: true,
          servedTitle: "Old title",
          servedDescription: "Old description",
        }),
      ],
    });
    expect(html).toContain("The ticket changed after this plan");
    expect(html).toContain("Old title");
    expect(html).toContain("Old description");
  });

  /**
   * A decided version names its decider, and gives only the time when the server sends no name.
   */
  test("names the decider, or only the time when the decider has no name", () => {
    const decidedAt = new Date(NOW).toISOString();
    const named = render({
      plans: [
        plan(1, "APPROVED", {
          decidedAt,
          decidedByFirstName: "Ada",
          decidedByLastName: "Lovelace",
        }),
      ],
    });
    expect(named).toContain("Decided by Ada Lovelace on");
    const unnamed = render({ plans: [plan(1, "APPROVED", { decidedAt })] });
    expect(unnamed).toContain("Decided on");
    expect(unnamed).not.toContain("Decided by");
  });

  /**
   * With the plan's feedback read from Plans, each version shows only its own feedback, quoted
   * lines and requested changes included, in place of the single decision line.
   */
  test("shows every version's feedback from Plans instead of only the decision", () => {
    const feedback = (
      id: string,
      versionNumber: number,
      decision: PlanFeedbackResponse["decision"],
      comment: string | null,
      lines: Partial<PlanFeedbackResponse> = {}
    ): PlanFeedbackResponse => ({
      id,
      versionNumber,
      reviewer: { id: "user-ada", name: "Ada Lovelace" },
      decision,
      comment,
      createdAt: new Date(NOW).toISOString(),
      ...lines,
    });
    planState.data = {
      data: {
        feedback: [
          feedback("f-1", 1, "COMMENT", "Keep the old lookup", {
            lineStart: 2,
            lineEnd: 3,
            quote: "Drop the lookup",
          }),
          feedback("f-2", 1, "REQUEST_CHANGES", "Split the migration"),
          feedback("f-3", 2, "COMMENT", "Looks better"),
        ],
      },
    };
    const html = render({
      plans: [
        plan(1, null, {
          decidedAt: new Date(NOW).toISOString(),
          decidedByFirstName: "Ada",
          decisionComment: "Split the migration",
        }),
        plan(2, "OPEN"),
      ],
    });
    expect(html).toContain("Keep the old lookup");
    expect(html).toContain("Drop the lookup");
    expect(html).toContain("Lines 2");
    expect(html).toContain("Requested changes");
    expect(html).toContain("Split the migration");
    expect(html).toContain("Looks better");
    // The feedback list names the decision, so the decision line goes.
    expect(html).not.toContain("Decided by");
    // Each version shows only its own feedback.
    expect(html.indexOf("Looks better")).toBeLessThan(html.indexOf("Keep the old lookup"));
    expect(html).not.toContain("on version");
  });

  /**
   * When Plans cannot be read, the version falls back to its decision and comment and says why the
   * feedback is missing.
   */
  test("shows the decision and why the feedback is missing when Plans cannot be read", () => {
    planState.error = new SkillsApiError("The server says no", 500, "GEN_INT_001");
    const html = render({
      plans: [
        plan(1, "CHANGES_REQUESTED", {
          decidedAt: new Date(NOW).toISOString(),
          decisionComment: "Split the migration",
        }),
      ],
    });
    expect(html).toContain("The feedback could not be loaded");
    expect(html).toContain("The server says no");
    expect(html).toContain("Decided on");
    expect(html).toContain("Split the migration");
  });

  /**
   * A running run whose session waits for a person shows the "Waiting for input" badge, not
   * "Waiting for you", because the reader is not who it waits for; a running run that does not
   * wait shows none.
   */
  test("marks a running run whose session waits for a person as a waiting session is marked", () => {
    const html = render({
      runs: [run({ state: "RUNNING", skillsSessionId: "session-1", waiting: true })],
    });
    expect(html).toContain("Waiting for input");
    expect(html).not.toContain("Waiting for you");
    expect(render({ runs: [run({ state: "RUNNING" })] })).not.toContain("Waiting for input");
  });

  /**
   * Each run shows the workflow path it follows and the release its session reported, or that none
   * was reported. The release is plain text, not a link, and a run without a workflow shows no
   * workflow line.
   */
  test("shows each run's workflow path and the release its session reported, or that none was reported", () => {
    const html = render({
      runs: [
        run({
          id: "run-2",
          kind: "BUILD",
          workflowPath: ".agents/workflows/agent-run-build.md",
          releaseNumber: 12,
        }),
        run({ id: "run-1" }),
      ],
    });
    expect(html).toContain(".agents/workflows/agent-run-build.md");
    expect(html).toContain(".agents/workflows/agent-run-plan.md");
    expect(html).toContain("Release 12");
    expect(html).toContain("Release not reported");
    // No release page link: the run names no repository, and release numbers count one repository's releases.
    expect(html).not.toContain("release=12");
    expect(render({ runs: [run({ workflowPath: null })] })).not.toContain("Workflow:");
  });

  /**
   * Start lists only the agents the server says the reader may start, in the server's order, and
   * never an agent that only has a run on the ticket.
   */
  test("offers Start with only the agents the server says the reader may start, in its order", () => {
    const runOnly = "9f8e7d6c-0000-4000-8000-000000000003";
    const html = render({
      startableAgents: [
        { id: "agent-2", name: "Alpha Bot" },
        { id: "agent-1", name: "Builder Bot" },
      ],
      runs: [run({ agentUserId: runOnly, agentName: "Retired Bot" })],
    });
    expect(html).toContain("Start a plan run");
    expect(html).toContain('value="agent-2"');
    expect(html).toContain('value="agent-1"');
    expect(html.indexOf(">Alpha Bot<")).toBeLessThan(html.indexOf(">Builder Bot<"));
    // An agent with only a run on the ticket is no option.
    expect(html).not.toContain(`value="${runOnly}"`);
    expect(html).not.toContain(">Retired Bot</option>");
    expect(html).toContain(">Start<");
  });

  /**
   * Each run names its agent by the name sent with the run, also an agent the reader may not start,
   * and never falls back to a short id while a name exists.
   */
  test("names each run's agent by the name the server sent, also one the reader may not start", () => {
    const html = render({
      startableAgents: [],
      runs: [
        run({
          id: "run-2",
          agentUserId: "9f8e7d6c-0000-4000-8000-000000000003",
          agentName: "Retired Bot",
        }),
        run({ id: "run-1" }),
      ],
    });
    expect(html).toContain(">Retired Bot<");
    expect(html).toContain(">Builder Bot<");
    expect(html).not.toContain("Agent 9f8e7d6c");
    expect(html).not.toContain("Agent agent-1");
  });

  /**
   * A run whose agent name is null or missing names its agent as unknown, never by its id, and
   * still links to that agent's runs.
   */
  test.each([
    ["null", null],
    ["missing", undefined],
  ] as const)("names an unknown agent when the run's agent name is %s", (_name, agentName) => {
    const html = render({
      runs: [run({ agentUserId: "9f8e7d6c-0000-4000-8000-000000000003", agentName })],
    });
    expect(html).toContain(">Unknown user<");
    expect(html).toContain('href="/runs?agentUserId=9f8e7d6c-0000-4000-8000-000000000003"');
    expect(html).not.toContain(">Agent 9f8e7d6c<");
  });

  /**
   * Without an agent the reader may start, Start shows no picker and no button, says who may start
   * an agent, and does not point to Kazan.
   */
  test("says no assigned agent is one the reader may start when the server offers none", () => {
    const html = render({ startableAgents: [] });
    expect(html).toContain("Start a plan run");
    expect(html).toContain("No agent assigned to this ticket is one you may start.");
    expect(html).toContain(
      escaped(
        "Only an admin or owner of the organization, or the agent's owner, may start an agent."
      )
    );
    expect(html).not.toContain("<select");
    expect(html).not.toContain(">Start<");
    expect(section(html, "agent-start-title")).not.toContain("Operate");
  });

  /**
   * Three plan runs within 24 hours replace Start with the plan run cap notice.
   */
  test("names the plan run cap when three plan runs started in 24 hours", () => {
    const html = render({ runs: [run({ id: "a" }), run({ id: "b" }), run({ id: "c" })] });
    expect(html).toContain("an agent makes at most 3 plans for a ticket in");
    expect(html).not.toContain("Start a plan run");
  });

  /**
   * An approved plan replaces Start with its notice, and an open run hides Start.
   */
  test("offers no Start after an approved plan or while a run is open", () => {
    const approved = render({ plans: [plan(1, "APPROVED")] });
    expect(approved).toContain("The plan is approved, so no new plan run starts.");
    expect(approved).not.toContain("Start a plan run");
    expect(render({ runs: [run({ state: "RUNNING" })] })).not.toContain("Start a plan run");
  });

  /**
   * The approved plan's notice points to Retry only while Retry shows, so a reader is never sent
   * to a button that is not there: not after a successful run, and next to the button after a
   * failed build.
   */
  test("points an approved plan to Retry only when the newest run offers it", () => {
    const succeeded = render({ plans: [plan(1, "APPROVED")], runs: [run({ state: "SUCCEEDED" })] });
    expect(succeeded).toContain("The plan is approved, so no new plan run starts.");
    expect(succeeded).not.toContain("Use Retry");
    const failed = render({
      plans: [plan(1, "APPROVED")],
      runs: [run({ kind: "BUILD", state: "FAILED" })],
    });
    expect(failed).toContain("Use Retry when the build failed.");
    expect(failed).toContain(">Retry<");
  });

  /**
   * An open run offers Cancel, which asks before it stops the agent; a failed newest run offers
   * Retry and shows its failure reason escaped, as text.
   */
  test("offers Cancel on an open run and Retry on the newest failed run", () => {
    const open = render({ runs: [run({ state: "RUNNING" })] });
    expect(open).toContain(">Cancel run<");
    expect(section(open, "agent-runs-title")).toContain('aria-haspopup="dialog"');
    const failed = render({ runs: [run({ state: "FAILED", failureReason: "Tests <failed>" })] });
    expect(failed).toContain(">Retry<");
    expect(failed).toContain("Tests &lt;failed&gt;");
  });

  /**
   * A run's web session gets a link only over https; a `javascript:` URL gets none.
   */
  test("links a run to its session only over https", () => {
    const linked = render({ runs: [run({ sessionUrl: "https://claude.ai/code/session_1" })] });
    expect(linked).toContain('href="https://claude.ai/code/session_1"');
    expect(linked).toContain("Open session");
    const unsafe = render({ runs: [run({ sessionUrl: "javascript:alert(1)" })] });
    expect(unsafe).not.toContain("Open session");
  });

  /**
   * A run whose session Skills recorded links to its Skills session page in the same tab, in place of
   * the web session.
   */
  test("links a run Skills recorded to its Skills session page in the same tab", () => {
    const html = render({
      runs: [
        run({
          sessionUrl: "https://claude.ai/code/session_1",
          skillsSessionId: "3f1c2a9e-1b7d-4c55-9f0a-2d7e8c1b4a60",
        }),
      ],
    });
    expect(html).toContain('href="/sessions/3f1c2a9e-1b7d-4c55-9f0a-2d7e8c1b4a60"');
    expect(html).toContain("Open session");
    expect(html).not.toContain('href="https://claude.ai/code/session_1"');
    expect(section(html, "agent-runs-title")).not.toContain('target="_blank"');
  });

  /**
   * The pull request section shows the repository and number, the state and CI badges and the
   * GitHub link. Only an open pull request tells the reader to review on GitHub, and no control
   * sends a review from Skills.
   */
  test("shows the pull request's state and CI, and the way to review only while it is open", () => {
    const open = render({ pullRequest: pullRequest() });
    expect(open).toContain(">acme/api</a> #7");
    expect(open).toContain('href="https://github.com/acme/api"');
    expect(open).toContain(">Open<");
    expect(open).toContain(">CI passed<");
    expect(open).toContain('href="https://github.com/acme/api/pull/7"');
    expect(open).toContain("Review it on GitHub");
    expect(open).not.toContain("Send review");
    for (const [state, label] of [
      ["MERGED", "Merged"],
      ["CLOSED", "Closed"],
    ] as const) {
      const html = render({ pullRequest: pullRequest({ state, ciState: "RED" }) });
      expect(html).toContain(`>${label}<`);
      expect(html).toContain(">CI failed<");
      expect(html).not.toContain("Review it on GitHub");
    }
  });

  /**
   * A refused start shows its words under Start: the plan run cap, a ticket outside TODO, an agent
   * that cannot start, and an agent caller.
   */
  test.each([
    ["a 429 at the cap", new SkillsApiError("Too many", 429, "GEN_API_004"), "Too many agent runs"],
    [
      "a 409 outside TODO",
      new SkillsApiError("Conflict", 409, "SKL_AGW_031"),
      "the ticket is not in TODO",
    ],
    [
      "a 422 for an agent that cannot start",
      new SkillsApiError("Invalid", 422, "SKL_AGW_011"),
      "not assigned to the ticket",
    ],
    ["a 403 for an agent", new SkillsApiError("Forbidden", 403, "AGT_SEC_002"), "only a person can"],
  ] as const)("shows %s next to Start", (_name, error, text) => {
    writes.start = { ...idle(), isError: true, error };
    const html = render({});
    expect(html).toContain("The run was not started.");
    expect(html).toContain(text);
  });

  /**
   * The heading names the ticket by its key and links it to its page in Kazan, in a new tab.
   */
  test("links the ticket's key to its page in Kazan", () => {
    const html = render({});
    expect(html).toContain('href="https://kazan.test/ticket/KZN-1"');
    expect(html).toContain('target="_blank"');
    expect(html).toContain("KZN-1");
    expect(html).toContain("in Operate");
  });

  /**
   * The queued run says why it has not started: here it is held for the ticket that changes the
   * same files.
   */
  test("shows why the queued run has not started", () => {
    const html = render({
      runs: [run({ state: "QUEUED" })],
      queue: {
        fireStatus: null,
        fireCount: 0,
        waitingForTicketId: "ticket-2",
        waitingForTicketKey: "KZN-2",
      },
    });
    expect(html).toContain("Held for KZN-2, which changes the same files.");
  });

  /**
   * The pull request section counts the pushes against their limit and says what the limit does.
   */
  test("shows the pushes of the pull request against their limit", () => {
    const html = render({ pullRequest: pullRequest({ fixRunsUsed: 3 }) });
    expect(html).toContain(
      "Pushes: 3 of 10 allowed. At 10, the ticket goes back to TODO for a person."
    );
  });

  /**
   * A reader who may not decide on the plan is offered to view the waiting version, not to review it.
   */
  test("offers to view, not review, the waiting version to a reader who may not decide", () => {
    const html = render({ plans: [plan(2, "OPEN")], callerCanDecide: false });
    expect(html).toContain("View plan v2");
    expect(html).not.toContain("Review plan v2");
  });

  /**
   * The flow status at the top names the current step and says in one sentence why the ticket
   * waits; a stopped run shows its failure reason in words, with the raw code kept on hover.
   */
  test("says where the ticket stands and why it waits", () => {
    const review = section(render({ plans: [plan(2, "OPEN")], runs: [run()] }), "agent-flow-title");
    expect(review).toContain(">Waiting<");
    expect(review).toContain('aria-current="step"');
    expect(review).toContain("Waiting for the review of plan v2.");

    const failed = section(
      render({
        runs: [run({ kind: "BUILD", state: "FAILED", failureReason: "DEADLINE_PASSED" })],
      }),
      "agent-flow-title"
    );
    expect(failed).toContain(">Stopped<");
    expect(failed).toContain("The build run failed, so the work stopped.");
    expect(failed).toContain("The run did not finish before its deadline.");
    expect(failed).toContain('title="DEADLINE_PASSED"');
    expect(failed).toContain("Use Retry on the newest run below to run it again.");

    const merged = section(
      render({ runs: [run({ kind: "BUILD" })], pullRequest: pullRequest({ state: "MERGED" }) }),
      "agent-flow-title"
    );
    expect(merged).toContain(">Done<");
    expect(merged).toContain("Pull request #7 is merged.");
    expect(merged).not.toContain('aria-current="step"');
  });

  /**
   * A build run names the plan version it works from and links to that version's card on the page.
   */
  test("links a build run to the plan version it works from", () => {
    const html = render({
      plans: [plan(1, null), plan(2, "APPROVED")],
      runs: [run({ kind: "BUILD", planId: "version-2" })],
    });
    expect(section(html, "agent-runs-title")).toContain('href="#plan-version-2"');
    expect(html).toContain('id="plan-version-2"');
  });

  /**
   * The heading names the ticket by its current title, over the title the newest plan read, and
   * shows its status in Kazan; an answer without them keeps the plan's title and shows no status.
   */
  test("heads the page with the ticket's title and status", () => {
    const html = render({
      ticketTitle: "Show why an agent run failed",
      ticketStatus: "IN_PROGRESS",
      plans: [plan(1, "OPEN", { servedTitle: "An older title" })],
    });
    expect(html).toContain(">Show why an agent run failed</h1>");
    expect(html).not.toContain(">An older title</h1>");
    expect(html).toContain('title="The ticket&#x27;s status in Operate"');
    expect(html).toContain(">In progress<");

    const older = render({ plans: [plan(1, "OPEN", { servedTitle: "An older title" })] });
    expect(older).toContain(">An older title</h1>");
    expect(older).not.toContain("status in Operate");
    expect(render({})).toContain(">Agent runs of a ticket</h1>");
  });

  /**
   * A failed run shows the detail its session gave under the reason, as text: markup stays
   * escaped and its line breaks are kept.
   */
  test("shows a failed run's detail as text, with its line breaks", () => {
    const detail = "mvn verify failed:\n  <b>AgentRunIT</b>";
    const html = section(
      render({
        runs: [
          run({
            kind: "BUILD",
            state: "FAILED",
            failureReason: "VERIFICATION_FAILED",
            failureDetail: detail,
          }),
        ],
      }),
      "agent-runs-title"
    );
    expect(html).toContain("Details from the agent:");
    expect(html).toContain(escaped(detail));
    expect(html).not.toContain("<b>");
    expect(html).toContain("whitespace-pre-wrap");
    expect(html.indexOf("Verification failed.")).toBeLessThan(html.indexOf("mvn verify failed"));

    const none = section(render({ runs: [run({ state: "FAILED" })] }), "agent-runs-title");
    expect(none).not.toContain("Details from the agent:");
  });

  /**
   * A merge conflict Skills reported on the head of an open pull request is flagged with the
   * commit's short SHA, linked to the commit; one on an earlier head says the head moved on; none
   * reported shows nothing.
   */
  test("shows the merge conflict Skills reported, by short SHA", () => {
    const atHead = section(
      render({ pullRequest: pullRequest({ conflictHeadSha: HEAD_SHA }) }),
      "agent-pull-request-title"
    );
    expect(atHead).toContain("Merge conflict at commit");
    expect(atHead).toContain(`href="https://github.com/acme/api/commit/${HEAD_SHA}"`);
    expect(atHead).toContain(">0123456<");
    expect(atHead).toContain("text-warning-text");

    const earlier = section(
      render({ pullRequest: pullRequest({ conflictHeadSha: "f".repeat(40) }) }),
      "agent-pull-request-title"
    );
    expect(earlier).toContain("The Skills app reported a merge conflict to the agent at commit");
    expect(earlier).toContain(">fffffff<");
    expect(earlier).toContain("has changed since");
    expect(earlier).not.toContain("text-warning-text");

    const none = section(render({ pullRequest: pullRequest() }), "agent-pull-request-title");
    expect(none).not.toContain("merge conflict");
    expect(none).not.toContain("Merge conflict");
  });
});
