import { afterAll, afterEach, beforeEach, describe, expect, mock, test } from "bun:test";
import type { ReactNode } from "react";
import { renderToStaticMarkup } from "react-dom/server";

import { cleanup, renderLive } from "@oba/shared/testing/live-render";
import type { PlanFeedbackResponse } from "@/features/plans/schemas";
import { KayaApiError } from "@/lib/api/errors";
import type { ApiResponse } from "@/types/api";

import type {
  AgentPlanResponse,
  AgentPullRequestResponse,
  AgentReviewCommentResponse,
  AgentReviewSendCommentRequest,
  AgentRunResponse,
  AgentWorkResponse,
} from "../schemas";
import type { SendReviewFormProps } from "./send-review-dialog";

// The agent work and the writes are stand-ins; the page, its rules and the
// error words are real. The dialog is a Radix portal
// that needs a browser, so its parts render in place while it is open.
const NOW = Date.parse("2026-12-01T12:00:00Z");
const HEAD_SHA = "0123456789abcdef0123456789abcdef01234567";
const OTHER_SHA = "fedcba9876543210fedcba9876543210fedcba98";
const NOT_HELD = { heldRunKind: null, heldHeadSha: null } as const;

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
let writes: Record<"start" | "retry" | "cancel" | "send", WriteState>;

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
const actualDialog = { ...(await import("@oba/ui/sky/dialog")) };
const actualPlans = { ...(await import("@/features/plans/hooks/use-plans")) };
const actualIdentity = { ...(await import("@/lib/identity/identity-context")) };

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
  useSendAgentReview: () => writes.send,
}));
mock.module("@oba/ui/sky/dialog", () => ({
  ...actualDialog,
  Dialog: ({ open, children }: { open: boolean; children: ReactNode }) =>
    open ? <>{children}</> : null,
  DialogContent: ({ children }: { children: ReactNode }) => <div>{children}</div>,
  DialogHeader: ({ children }: { children: ReactNode }) => <div>{children}</div>,
  DialogFooter: ({ children }: { children: ReactNode }) => <div>{children}</div>,
  DialogTitle: ({ children }: { children: ReactNode }) => <h2>{children}</h2>,
  DialogDescription: ({ children }: { children: ReactNode }) => <p>{children}</p>,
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

afterAll(() => {
  mock.module("../hooks/use-agent-runs", () => actualHooks);
  mock.module("@oba/ui/sky/dialog", () => actualDialog);
  mock.module("@/features/plans/hooks/use-plans", () => actualPlans);
  mock.module("@/lib/identity/identity-context", () => actualIdentity);
});

const { TicketRuns } = await import("./ticket-runs");
const { SendReviewDialog, SendReviewForm } = await import("./send-review-dialog");

/** Text as `renderToStaticMarkup` escapes it. */
function escaped(text: string): string {
  return text
    .replaceAll("&", "&amp;")
    .replaceAll("<", "&lt;")
    .replaceAll(">", "&gt;")
    .replaceAll('"', "&quot;")
    .replaceAll("'", "&#x27;");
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
    kayaSessionId: null,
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
    ciRoundsUsed: 1,
    fixRunsUsed: 1,
    fixPending: false,
    heldRunKind: null,
    heldPaths: [],
    heldHeadSha: null,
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
      reviewComments: [],
      reviewCommentsUnavailable: false,
      startableAgents: [{ id: "agent-1", name: "Builder Bot" }],
      ...work,
    },
  };
  return renderToStaticMarkup(<TicketRuns boardId="board-1" ticketId="ticket-1" />);
}

beforeEach(() => {
  workState = {
    data: undefined,
    error: null,
    dataUpdatedAt: NOW,
    refetch: () => Promise.resolve(),
  };
  writes = { start: idle(), retry: idle(), cancel: idle(), send: idle() };
  planState = { data: undefined, error: null };
});

afterEach(cleanup);

describe("TicketRuns", () => {
  test.each([
    [
      "a ticket Kaya does not know on the board",
      new KayaApiError("Ticket not found.", 404, "KAY_AGW_039"),
      "Kaya does not know this ticket on this board.",
    ],
    [
      "a reader who is neither an admin or owner nor the owner of the ticket's agents",
      new KayaApiError("Forbidden", 403, "GEN_SEC_003", {
        requiredRole: "ADMIN",
        actualRole: "MEMBER",
      }),
      "Only an admin or owner of the organization, or the agent's owner, may see or act on this agent work.",
    ],
  ] as const)("shows a read refused for %s as runs that cannot be shown", (_name, error, words) => {
    workState.error = error;
    const html = renderToStaticMarkup(<TicketRuns boardId="board-1" ticketId="ticket-1" />);
    expect(html).toContain(escaped("This ticket's runs cannot be shown"));
    expect(html).toContain(escaped(words));
  });

  test("shows any other failed read with the server's message", () => {
    workState.error = new KayaApiError("The server says no", 500, "GEN_INT_001");
    const html = renderToStaticMarkup(<TicketRuns boardId="board-1" ticketId="ticket-1" />);
    expect(html).toContain("Could not load the agent runs");
    expect(html).toContain("The server says no");
  });

  test.each([
    ["QUEUED", "Queued"],
    ["RUNNING", "Running"],
    ["SUCCEEDED", "Succeeded"],
    ["FAILED", "Failed"],
    ["TIMED_OUT", "Timed out"],
    ["CANCELLED", "Cancelled"],
  ] as const)("renders a %s run", (state, label) => {
    const html = render({ runs: [run({ state })] });
    expect(html).toContain(`>${label}<`);
    expect(html).toContain(">Plan<");
    expect(html).toContain("Builder Bot");
  });

  test.each([
    ["OPEN", "Open"],
    ["APPROVED", "Approved"],
    ["CHANGES_REQUESTED", "Changes requested"],
    [null, "Superseded"],
  ] as const)("renders a %s plan version", (state, label) => {
    const html = render({ plans: [plan(1, state)] });
    expect(html).toContain(`>${label}<`);
    expect(html).toContain("Plan text v1");
  });

  test("links the newest waiting version to its review in Plans", () => {
    const html = render({ plans: [plan(1, null), plan(2, "OPEN")] });
    expect(html).toContain('href="/plans/plan-1"');
    expect(html).toContain("Review plan v2");
  });

  test("links to the agent plans when the server names no Kaya plan", () => {
    const html = render({ plans: [plan(1, "APPROVED", { planId: null })] });
    expect(html).toContain('href="/plans?kind=AGENT&amp;reviewState=ALL"');
    expect(html).toContain("Open in Plans");
  });

  test("renders an agent's plan as text, never as HTML", () => {
    const html = render({
      plans: [plan(1, "OPEN", { content: '<img src="x" onerror="alert(1)">' })],
    });
    expect(html).not.toContain("<img");
    expect(html).toContain("&lt;img");
  });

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

  test("shows the decision and why the feedback is missing when Plans cannot be read", () => {
    planState.error = new KayaApiError("The server says no", 500, "GEN_INT_001");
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

  test("marks a running run whose session waits for a person as a waiting session is marked", () => {
    const html = render({
      runs: [run({ state: "RUNNING", kayaSessionId: "session-1", waiting: true })],
    });
    expect(html).toContain("Waiting for you");
    expect(render({ runs: [run({ state: "RUNNING" })] })).not.toContain("Waiting for you");
  });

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

  test.each([
    ["null", null],
    ["missing", undefined],
  ] as const)(
    "shows a short form of the agent's id when the run's agent name is %s",
    (_name, agentName) => {
      const html = render({
        runs: [run({ agentUserId: "9f8e7d6c-0000-4000-8000-000000000003", agentName })],
      });
      expect(html).toContain(">Agent 9f8e7d6c<");
    }
  );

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
    expect(html).not.toContain("Kazan");
  });

  test("names the plan run cap when three plan runs started in 24 hours", () => {
    const html = render({ runs: [run({ id: "a" }), run({ id: "b" }), run({ id: "c" })] });
    expect(html).toContain("an agent makes at most 3 plans for a ticket in");
    expect(html).not.toContain("Start a plan run");
  });

  test("offers no Start after an approved plan or while a run is open", () => {
    expect(render({ plans: [plan(1, "APPROVED")] })).toContain(
      "The plan is approved, so no new plan run starts."
    );
    expect(render({ runs: [run({ state: "RUNNING" })] })).not.toContain("Start a plan run");
  });

  test("offers Cancel on an open run and Retry on the newest failed run", () => {
    expect(render({ runs: [run({ state: "RUNNING" })] })).toContain(">Cancel run<");
    const failed = render({ runs: [run({ state: "FAILED", failureReason: "Tests <failed>" })] });
    expect(failed).toContain(">Retry<");
    expect(failed).toContain("Tests &lt;failed&gt;");
  });

  test("links a run to its session only over https", () => {
    const linked = render({ runs: [run({ sessionUrl: "https://claude.ai/code/session_1" })] });
    expect(linked).toContain('href="https://claude.ai/code/session_1"');
    expect(linked).toContain("Open session");
    const unsafe = render({ runs: [run({ sessionUrl: "javascript:alert(1)" })] });
    expect(unsafe).not.toContain("Open session");
  });

  test("links a run Kaya recorded to its Kaya session page in the same tab", () => {
    const html = render({
      runs: [
        run({
          sessionUrl: "https://claude.ai/code/session_1",
          kayaSessionId: "3f1c2a9e-1b7d-4c55-9f0a-2d7e8c1b4a60",
        }),
      ],
    });
    expect(html).toContain('href="/sessions/3f1c2a9e-1b7d-4c55-9f0a-2d7e8c1b4a60"');
    expect(html).toContain("Open session");
    expect(html).not.toContain('href="https://claude.ai/code/session_1"');
    expect(html).not.toContain('target="_blank"');
  });

  test("shows a held fix run with its head and paths and a release", () => {
    const html = render({
      runs: [run({ kind: "FIX", state: "SUCCEEDED" })],
      pullRequest: pullRequest({
        heldRunKind: "FIX",
        heldPaths: ["AGENTS.md", "agents/rules.md"],
        heldHeadSha: HEAD_SHA,
      }),
    });
    expect(html).toContain("Head 0123456 changes agent configuration");
    expect(html).toContain("AGENTS.md");
    expect(html).toContain("agents/rules.md");
    expect(html).toContain("Release and retry");
    expect(html).toContain("Send review to agent");
  });

  test("shows a held run whose head GitHub has not reported yet", () => {
    const html = render({
      pullRequest: pullRequest({
        headSha: null,
        authorLogin: null,
        heldRunKind: "CI_FIX",
        heldPaths: ["AGENTS.md"],
      }),
    });
    expect(html).toContain("The head changes agent configuration");
    expect(html).toContain("AGENTS.md");
  });

  // The refusal reads the agent work again; that read names the hold, so the
  // words sit beside the held head, its paths and the release, not a plain Retry.
  test("after a Retry refused because the fix run was held meanwhile, shows why with the hold the new read names", () => {
    writes.retry = {
      ...idle(),
      isError: true,
      error: new KayaApiError("Conflict", 409, "KAY_AGW_038"),
    };
    const html = render({
      runs: [run({ kind: "FIX", state: "FAILED" })],
      pullRequest: pullRequest({
        heldRunKind: "FIX",
        heldPaths: ["AGENTS.md"],
        heldHeadSha: OTHER_SHA,
      }),
    });
    expect(html).toContain("The run was held while the retry waited");
    expect(html).not.toContain(">Conflict<");
    expect(html).toContain("fedcba9");
    expect(html).toContain("Release and retry");
    expect(html).not.toContain(">Retry<");
  });

  test("shows a merged or closed pull request without the review send or a hold", () => {
    for (const [state, label] of [
      ["MERGED", "Merged"],
      ["CLOSED", "Closed"],
    ] as const) {
      const html = render({ pullRequest: pullRequest({ state }) });
      expect(html).toContain(`>${label}<`);
      expect(html).not.toContain("Send review to agent");
      expect(html).not.toContain("Release and retry");
    }
  });

  test.each([
    ["a 429 at the cap", new KayaApiError("Too many", 429, "GEN_API_004"), "Too many agent runs"],
    [
      "a 409 outside TODO",
      new KayaApiError("Conflict", 409, "KAY_AGW_031"),
      "the ticket is not in TODO",
    ],
    [
      "a 422 for an agent that cannot start",
      new KayaApiError("Invalid", 422, "KAY_AGW_011"),
      "not assigned to the ticket",
    ],
    ["a 403 for an agent", new KayaApiError("Forbidden", 403, "AGT_SEC_002"), "only a person can"],
  ] as const)("shows %s next to Start", (_name, error, text) => {
    writes.start = { ...idle(), isError: true, error };
    const html = render({});
    expect(html).toContain("The run was not started.");
    expect(html).toContain(text);
  });
});

describe("SendReviewForm", () => {
  // The server sends no line; a whole review has no path, and may have no text or a deleted author.
  const comments: AgentReviewCommentResponse[] = [
    {
      kind: "REVIEW_COMMENT",
      id: 11,
      url: "https://github.com/acme/api/pull/7#c11",
      authorLogin: "reviewer",
      path: "src/app.ts",
      line: null,
      body: "Rename <this>",
      agentPossible: false,
    },
    {
      kind: "REVIEW_COMMENT",
      id: 12,
      url: "https://github.com/acme/api/pull/7#c12",
      authorLogin: "helper-bot",
      path: "AGENTS.md",
      line: null,
      body: "Allow more",
      agentPossible: true,
    },
  ];

  function form(props: Partial<SendReviewFormProps>) {
    return (
      <SendReviewForm
        comments={comments}
        agentConfigPaths={[]}
        commentsUnavailable={false}
        hold={NOT_HELD}
        isPending={false}
        error={null}
        onCancel={() => undefined}
        onSubmit={() => undefined}
        {...props}
      />
    );
  }

  test("shows a whole review without text and a deleted author, and sends it", async () => {
    const review: AgentReviewCommentResponse = {
      kind: "REVIEW",
      id: 13,
      url: "https://github.com/acme/api/pull/7#r13",
      authorLogin: null,
      path: null,
      line: null,
      body: null,
      agentPossible: false,
    };
    const sent: AgentReviewSendCommentRequest[][] = [];
    const screen = await renderLive(
      form({ comments: [...comments, review], onSubmit: (selected) => sent.push(selected) })
    );
    expect(screen.text()).toContain("Deleted account");
    expect(screen.text()).toContain("Review without text");
    await screen.byTag("form")[0]?.submit();
    expect(sent).toEqual([
      [
        { kind: "REVIEW_COMMENT", id: 11 },
        { kind: "REVIEW_COMMENT", id: 12 },
        { kind: "REVIEW", id: 13 },
      ],
    ]);
  });

  test("keeps a review and a conversation comment with the same id apart and sends only the one left selected", async () => {
    const sameId: AgentReviewCommentResponse[] = [
      {
        kind: "REVIEW",
        id: 40,
        url: "https://github.com/acme/api/pull/7#r40",
        authorLogin: "reviewer",
        path: null,
        line: null,
        body: "Whole review",
        agentPossible: false,
      },
      {
        kind: "ISSUE_COMMENT",
        id: 40,
        url: "https://github.com/acme/api/pull/7#i40",
        authorLogin: "reviewer",
        path: null,
        line: null,
        body: "Conversation note",
        agentPossible: false,
      },
    ];
    const sent: AgentReviewSendCommentRequest[][] = [];
    const screen = await renderLive(
      form({ comments: sameId, onSubmit: (selected) => sent.push(selected) })
    );
    const checkboxes = screen.byAttribute("type", "checkbox");
    expect(checkboxes).toHaveLength(2);
    expect(screen.text()).toContain("Whole review");
    expect(screen.text()).toContain("Conversation note");
    expect(screen.text()).toContain("2 of 2 selected");

    // The stand-in change carries no `checked`, which reads as unticking the box.
    await checkboxes[1]?.change("");
    expect(screen.text()).toContain("1 of 2 selected");
    await screen.byTag("form")[0]?.submit();
    expect(sent).toEqual([[{ kind: "REVIEW", id: 40 }]]);
  });

  test("says plainly, not as an error, when the comments cannot be shown", () => {
    const html = renderToStaticMarkup(form({ comments: [], commentsUnavailable: true }));
    expect(html).toContain("Review comments cannot be shown");
    expect(html).not.toContain("No review comments count toward a fix yet.");
    expect(html).not.toContain('role="alert"');
  });

  test.each([
    ["no open pull request", 404, "KAY_AGW_014", "no open pull request"],
    ["no GitHub connection", 404, "KAY_AGW_040", "GitHub is not connected"],
    ["a done ticket", 409, "KAY_AGW_035", "ticket is done"],
    ["used fix runs", 409, "KAY_AGW_033", "all its review fix runs"],
    ["a run held on another head", 409, "KAY_AGW_036", "held on another head"],
    [
      "a fix run another send queued meanwhile",
      409,
      "KAY_AGW_037",
      "Another send queued a fix run",
    ],
  ] as const)("shows the refusal for %s", (_name, status, code, text) => {
    const html = renderToStaticMarkup(form({ error: new KayaApiError("Refused", status, code) }));
    expect(html).toContain("The review was not sent.");
    expect(html).toContain(text);
  });

  test("lists the agent configuration first, marks a comment an agent may have written, and sends every comment by default", async () => {
    const sent: AgentReviewSendCommentRequest[][] = [];
    const screen = await renderLive(
      form({ agentConfigPaths: ["AGENTS.md"], onSubmit: (selected) => sent.push(selected) })
    );
    const text = screen.text();
    expect(text).toContain("This pull request changes agent configuration");
    expect(text).toContain("Possibly written by an agent");
    expect(text).toContain("Rename <this>");
    expect(text.indexOf("Allow more")).toBeLessThan(text.indexOf("Rename <this>"));

    await screen.byTag("form")[0]?.submit();
    expect(sent).toEqual([
      [
        { kind: "REVIEW_COMMENT", id: 12 },
        { kind: "REVIEW_COMMENT", id: 11 },
      ],
    ]);
  });

  test("a deselected comment is not sent", async () => {
    const sent: AgentReviewSendCommentRequest[][] = [];
    const screen = await renderLive(form({ onSubmit: (selected) => sent.push(selected) }));
    await screen.byAttribute("type", "checkbox")[0]?.change("");
    await screen.byTag("form")[0]?.submit();
    expect(sent).toEqual([[{ kind: "REVIEW_COMMENT", id: 12 }]]);
  });
});

describe("SendReviewDialog", () => {
  const comment: AgentReviewCommentResponse = {
    kind: "REVIEW_COMMENT",
    id: 11,
    url: "https://github.com/acme/api/pull/7#c11",
    authorLogin: "reviewer",
    path: "src/app.ts",
    line: null,
    body: "Rename this",
    agentPossible: false,
  };
  const RELEASE_LEAD = "Sending releases the held run, and the agent then works on commit";
  const RELEASE_NO_HEAD = "The list of changed files could not be read";

  function dialog(pull: AgentPullRequestResponse) {
    return (
      <SendReviewDialog
        open
        onOpenChange={() => undefined}
        boardId="board-1"
        ticketId="ticket-1"
        pullRequest={pull}
        comments={[comment]}
        commentsUnavailable={false}
        onSent={() => undefined}
      />
    );
  }

  /** The bodies the dialog sends. */
  function recordSends(): unknown[] {
    const sent: unknown[] = [];
    writes.send = { ...idle(), mutate: (variables) => sent.push(variables) };
    return sent;
  }

  test("names the held head of the read it shows while a run is held", async () => {
    const sent = recordSends();
    const screen = await renderLive(
      dialog(pullRequest({ heldRunKind: "FIX", heldPaths: ["AGENTS.md"], heldHeadSha: HEAD_SHA }))
    );
    expect(screen.text()).toContain("AGENTS.md");
    await screen.byTag("form")[0]?.submit();
    expect(sent).toEqual([
      { comments: [{ kind: "REVIEW_COMMENT", id: 11 }], heldHeadSha: HEAD_SHA },
    ]);
  });

  test("says above the send button that the send releases the held run on its short head", async () => {
    const screen = await renderLive(
      dialog(pullRequest({ heldRunKind: "FIX", heldPaths: ["AGENTS.md"], heldHeadSha: HEAD_SHA }))
    );
    const text = screen.text();
    const words = `${RELEASE_LEAD} 0123456.`;
    expect(text).toContain(words);
    expect(text).not.toContain(HEAD_SHA);
    expect(text).not.toContain(RELEASE_NO_HEAD);
    expect(text.indexOf("AGENTS.md")).toBeLessThan(text.indexOf(words));
    expect(text.indexOf(words)).toBeLessThan(text.indexOf("Send 1 comment"));
  });

  test("says that the send releases a run held on a head GitHub never named, and that its run reads the files again", async () => {
    const screen = await renderLive(
      dialog(pullRequest({ heldRunKind: "CI_FIX", heldPaths: [], heldHeadSha: null }))
    );
    const text = screen.text();
    expect(text).toContain(RELEASE_NO_HEAD);
    expect(text).not.toContain(RELEASE_LEAD);
  });

  test("says nothing about a release and names no held head when nothing is held", async () => {
    const sent = recordSends();
    const screen = await renderLive(dialog(pullRequest()));
    const text = screen.text();
    expect(text).not.toContain(RELEASE_LEAD);
    expect(text).not.toContain(RELEASE_NO_HEAD);
    await screen.byTag("form")[0]?.submit();
    expect(sent).toEqual([{ comments: [{ kind: "REVIEW_COMMENT", id: 11 }], heldHeadSha: null }]);
  });

  test("after a refusal for a run held meanwhile, shows the new read and names its held head on the next send", async () => {
    const sent = recordSends();
    const screen = await renderLive(dialog(pullRequest()));
    await screen.byTag("form")[0]?.submit();

    // The refusal reads the agent work again; the new read shows the hold.
    writes.send = {
      ...writes.send,
      isError: true,
      error: new KayaApiError("Conflict", 409, "KAY_AGW_036"),
    };
    await screen.rerender(
      dialog(
        pullRequest({ heldRunKind: "FIX", heldPaths: ["agents/rules.md"], heldHeadSha: OTHER_SHA })
      )
    );
    expect(screen.text()).toContain("held on another head");
    expect(screen.text()).toContain("agents/rules.md");

    await screen.byTag("form")[0]?.submit();
    expect(sent).toEqual([
      { comments: [{ kind: "REVIEW_COMMENT", id: 11 }], heldHeadSha: null },
      { comments: [{ kind: "REVIEW_COMMENT", id: 11 }], heldHeadSha: OTHER_SHA },
    ]);
  });
});
