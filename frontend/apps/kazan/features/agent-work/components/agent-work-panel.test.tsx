import { afterAll, afterEach, beforeEach, describe, expect, mock, test } from "bun:test";
import type { ReactElement, ReactNode } from "react";
import { renderToStaticMarkup } from "react-dom/server";
import { NextIntlClientProvider } from "next-intl";
import { ApiError } from "@oba/shared/api/axios";
import { cleanup, renderLive } from "@oba/shared/testing/live-render";
import en from "@/locales/en.json";
import type {
  AgentPlanResponse,
  AgentPullRequestResponse,
  AgentReviewCommentResponse,
  AgentReviewSendCommentRequest,
  AgentRunResponse,
  AgentWorkResponse,
} from "../schemas";
import type { AgentWorkTicket } from "./agent-work-panel";
import type { SendReviewFormProps } from "./send-review-dialog";

// The agent work, the reader's access and the writes are stand-ins; the
// panel, its rules, the error words and the messages are real.
const NOW = Date.parse("2026-12-01T12:00:00Z");
const HEAD_SHA = "0123456789abcdef0123456789abcdef01234567";
const OTHER_SHA = "fedcba9876543210fedcba9876543210fedcba98";
const NOT_HELD = { heldRunKind: null, heldHeadSha: null } as const;

interface WriteState {
  isPending: boolean;
  isError: boolean;
  error: Error | null;
  variables: unknown;
  mutate: (variables?: unknown, options?: unknown) => void;
  reset: () => void;
}

let workState: { data: AgentWorkResponse | undefined; isError: boolean; error: Error | null; isFetching: boolean; dataUpdatedAt: number; refetch: () => Promise<unknown> };
let canControl: boolean;
let writes: Record<"decide" | "start" | "retry" | "cancel" | "send", WriteState>;

function idle(): WriteState {
  return { isPending: false, isError: false, error: null, variables: undefined, mutate: () => undefined, reset: () => undefined };
}

const actualHooks = { ...(await import("../hooks/use-agent-work")) };
const actualApprovalPanel = { ...(await import("@/features/pull-request-approvals/components/pull-request-approval-panel")) };
const actualApprovalHooks = { ...(await import("@/features/pull-request-approvals/hooks/use-pull-request-approvals")) };
const actualCheckbox = { ...(await import("@/components/ui/checkbox")) };
const actualDialog = { ...(await import("@/components/ui/dialog")) };

mock.module("../hooks/use-agent-work", () => ({
  ...actualHooks,
  useAgentWork: () => workState,
  useAgentWorkAccess: () => ({ canControl }),
  useDecideAgentPlan: () => writes.decide,
  useStartAgentRun: () => writes.start,
  useRetryAgentRun: () => writes.retry,
  useCancelAgentRun: () => writes.cancel,
  useSendAgentReview: () => writes.send,
}));
mock.module("@/features/pull-request-approvals/components/pull-request-approval-panel", () => ({
  ...actualApprovalPanel,
  PullRequestApprovalPanel: () => <div>embedded approval view</div>,
}));
mock.module("@/features/pull-request-approvals/hooks/use-pull-request-approvals", () => ({
  ...actualApprovalHooks,
  usePullRequestApprovalView: () => ({ data: undefined, isError: false }),
}));

// The Radix checkbox measures its indicator with browser styles the test DOM
// lacks; a stand-in with the same props keeps the selection logic real.
mock.module("@/components/ui/checkbox", () => ({
  ...actualCheckbox,
  Checkbox: ({ checked, onCheckedChange }: { checked: boolean; onCheckedChange: (checked: boolean) => void }) => (
    <button type="button" role="checkbox" aria-checked={checked} onClick={() => onCheckedChange(!checked)} />
  ),
}));

// The Radix dialog draws into a portal outside the rendered tree; a stand-in
// draws its content in place while it is open, so the send dialog's own
// wiring runs.
mock.module("@/components/ui/dialog", () => ({
  ...actualDialog,
  Dialog: ({ open, children }: { open: boolean; children: ReactNode }) => (open ? <>{children}</> : null),
  DialogContent: ({ children }: { children: ReactNode }) => <div>{children}</div>,
  DialogTitle: ({ children }: { children: ReactNode }) => <h2>{children}</h2>,
  DialogDescription: ({ children }: { children: ReactNode }) => <p>{children}</p>,
}));

afterAll(() => {
  mock.module("@/components/ui/dialog", () => actualDialog);
  mock.module("@/components/ui/checkbox", () => actualCheckbox);
  mock.module("../hooks/use-agent-work", () => actualHooks);
  mock.module("@/features/pull-request-approvals/components/pull-request-approval-panel", () => actualApprovalPanel);
  mock.module("@/features/pull-request-approvals/hooks/use-pull-request-approvals", () => actualApprovalHooks);
});

const { AgentWorkPanel } = await import("./agent-work-panel");
const { PlanDecisionForm } = await import("./plan-decision-dialog");
const { SendReviewDialog, SendReviewForm } = await import("./send-review-dialog");

const messages = en.agentWork;
/** The release words up to the held head, which differs per hold. */
const RELEASE_HELD_LEAD = messages.review.releaseHeld.slice(0, messages.review.releaseHeld.indexOf("{sha}"));

/** Text as `renderToStaticMarkup` escapes it. */
function escaped(text: string): string {
  return text
    .replaceAll("&", "&amp;")
    .replaceAll("<", "&lt;")
    .replaceAll(">", "&gt;")
    .replaceAll('"', "&quot;")
    .replaceAll("'", "&#x27;");
}

function withIntl(element: ReactElement) {
  return (
    <NextIntlClientProvider locale="en" messages={en} timeZone="UTC">
      {element}
    </NextIntlClientProvider>
  );
}

const agent = {
  id: "assignee-1",
  userId: "agent-1",
  email: "builder@example.com",
  firstName: "Builder",
  lastName: "Bot",
  kind: "AGENT",
  agentRole: null,
  agentFlow: "ROUTINE",
  agentProvider: null,
} as unknown as NonNullable<AgentWorkTicket["assignees"]>[number];

function ticket(overrides: Partial<AgentWorkTicket> = {}): AgentWorkTicket {
  return { id: "ticket-1", status: "TODO", assignees: [agent], ...overrides };
}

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
    createdAt: new Date(NOW - 60 * 60 * 1000).toISOString(),
    startedAt: null,
    deadlineAt: null,
    finishedAt: null,
    ...overrides,
  };
}

function plan(versionNumber: number, state: AgentPlanResponse["state"], overrides: Partial<AgentPlanResponse> = {}): AgentPlanResponse {
  return {
    id: `plan-${versionNumber}`,
    versionNumber,
    sha256: "0".repeat(64),
    state,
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

function render(work: Partial<AgentWorkResponse>, ticketOverrides: Partial<AgentWorkTicket> = {}): string {
  workState.data = {
    runs: [],
    plans: [],
    pullRequest: null,
    reviewComments: [],
    callerCanDecide: true,
    reviewCommentsUnavailable: false,
    ...work,
  };
  return renderToStaticMarkup(withIntl(<AgentWorkPanel boardId="board-1" ticket={ticket(ticketOverrides)} />));
}

beforeEach(() => {
  workState = { data: undefined, isError: false, error: null, isFetching: false, dataUpdatedAt: NOW, refetch: () => Promise.resolve() };
  canControl = true;
  writes = { decide: idle(), start: idle(), retry: idle(), cancel: idle(), send: idle() };
});

afterEach(cleanup);

describe("AgentWorkPanel", () => {
  test("renders nothing on a ticket without an agent assignee", () => {
    expect(render({}, { assignees: [] })).toBe("");
  });

  test("shows a failed read with the server's message", () => {
    workState.isError = true;
    workState.error = new ApiError("Board not found", { status: 404, code: "KAZ_NOT_001" });
    const html = renderToStaticMarkup(withIntl(<AgentWorkPanel boardId="board-1" ticket={ticket()} />));
    expect(html).toContain(escaped(messages.loadFailed));
    expect(html).toContain("Board not found");
    expect(html).toContain(messages.retryLoad);
  });

  test.each(["QUEUED", "RUNNING", "SUCCEEDED", "FAILED", "TIMED_OUT", "CANCELLED"] as const)("renders a %s run", (state) => {
    const html = render({ runs: [run({ state })] }, { status: "IN_PROGRESS" });
    expect(html).toContain(messages.runs.state[state]);
    expect(html).toContain(messages.runs.kind.PLAN);
  });

  test.each(["PROPOSED", "APPROVED", "REJECTED", "SUPERSEDED"] as const)("renders a %s plan version", (state) => {
    const html = render({ plans: [plan(1, state)] }, { status: "IN_PROGRESS" });
    expect(html).toContain(messages.plans.state[state]);
    expect(html).toContain("Plan text v1");
  });

  test("offers Approve and Reject only on the newest PROPOSED version for an approver", () => {
    const html = render({ plans: [plan(1, "REJECTED"), plan(2, "PROPOSED")] }, { status: "IN_PROGRESS" });
    expect(html.split(`>${messages.plans.approve}<`).length - 1).toBe(1);
    expect(html.split(`>${messages.plans.reject}<`).length - 1).toBe(1);
  });

  test("offers no decision to a reader who is not an approver, or on a version that is not the newest", () => {
    expect(render({ plans: [plan(1, "PROPOSED")], callerCanDecide: false })).not.toContain(`>${messages.plans.approve}<`);
    expect(render({ plans: [plan(1, "PROPOSED"), plan(2, "SUPERSEDED")] })).not.toContain(`>${messages.plans.approve}<`);
  });

  test("renders an agent's plan as text, never as HTML", () => {
    const html = render({ plans: [plan(1, "PROPOSED", { content: '<img src="x" onerror="alert(1)">' })] });
    expect(html).not.toContain("<img");
    expect(html).toContain("&lt;img");
  });

  test("says when the ticket changed after the plan and shows what the plan used", () => {
    const html = render({
      plans: [plan(1, "PROPOSED", { ticketChanged: true, servedTitle: "Old title", servedDescription: "Old description" })],
    });
    expect(html).toContain(messages.plans.ticketChanged.title);
    expect(html).toContain("Old title");
    expect(html).toContain("Old description");
  });

  test("offers Start only in TODO and names why otherwise", () => {
    expect(render({})).toContain("Start Builder Bot");
    const notTodo = render({}, { status: "IN_PROGRESS" });
    expect(notTodo).toContain(escaped(messages.start.notTodo));
    expect(notTodo).not.toContain("Start Builder Bot");
  });

  test("names the plan run cap when three plan runs started in 24 hours", () => {
    const html = render({ runs: [run({ id: "a" }), run({ id: "b" }), run({ id: "c" })] });
    expect(html).toContain(escaped("an agent makes at most 3 plans for a ticket in 24 hours"));
    expect(html).not.toContain("Start Builder Bot");
  });

  test("offers Cancel on an open run and Retry on the newest failed run", () => {
    expect(render({ runs: [run({ state: "RUNNING" })] }, { status: "IN_PROGRESS" })).toContain(messages.runs.cancel);
    const failed = render({ runs: [run({ state: "FAILED", failureReason: "Tests <failed>" })] }, { status: "IN_PROGRESS" });
    expect(failed).toContain(`>${messages.runs.retry}<`);
    expect(failed).toContain("Tests &lt;failed&gt;");
  });

  test("offers no control to a reader below MEMBER or to an agent", () => {
    canControl = false;
    const html = render({ runs: [run({ state: "FAILED" })] });
    expect(html).not.toContain(`>${messages.runs.retry}<`);
    expect(html).not.toContain("Start Builder Bot");
  });

  test("shows a held fix run with its head and paths and a release", () => {
    const html = render(
      {
        runs: [run({ kind: "FIX", state: "SUCCEEDED" })],
        pullRequest: pullRequest({
          heldRunKind: "FIX",
          heldPaths: ["AGENTS.md", "agents/rules.md"],
          heldHeadSha: HEAD_SHA,
        }),
      },
      { status: "IN_REVIEW" },
    );
    expect(html).toContain("0123456");
    expect(html).toContain("AGENTS.md");
    expect(html).toContain("agents/rules.md");
    expect(html).toContain(messages.held.release);
    expect(html).toContain(messages.review.open);
    expect(html).toContain("embedded approval view");
  });

  test("shows a held run whose head GitHub has not reported yet", () => {
    const html = render(
      { pullRequest: pullRequest({ headSha: null, authorLogin: null, heldRunKind: "CI_FIX", heldPaths: ["AGENTS.md"] }) },
      { status: "IN_REVIEW" },
    );
    expect(html).toContain(escaped(messages.held.descriptionNoHead));
    expect(html).toContain("AGENTS.md");
  });

  // The refusal reads the agent work again; that read names the hold, so the
  // words sit beside the held head, its paths and the release, not a plain Retry.
  test("after a Retry refused because the fix run was held meanwhile, shows why with the hold the new read names", () => {
    writes.retry = { ...idle(), isError: true, error: new ApiError("Conflict", { status: 409, code: "KAZ_STA_047" }) };
    const html = render(
      {
        runs: [run({ kind: "FIX", state: "FAILED" })],
        pullRequest: pullRequest({ heldRunKind: "FIX", heldPaths: ["AGENTS.md"], heldHeadSha: OTHER_SHA }),
      },
      { status: "IN_REVIEW" },
    );
    expect(html).toContain(escaped(messages.errors.heldDuringRetry));
    expect(html).not.toContain(">Conflict<");
    expect(html).toContain("fedcba9");
    expect(html).toContain("AGENTS.md");
    expect(html).toContain(messages.held.release);
    expect(html).not.toContain(`>${messages.runs.retry}<`);
  });

  test("shows a merged or closed pull request without the review send, the approval or a hold", () => {
    for (const state of ["MERGED", "CLOSED"] as const) {
      const html = render({ pullRequest: pullRequest({ state }) }, { status: "DONE" });
      expect(html).toContain(`>${messages.pullRequest.state[state]}<`);
      expect(html).not.toContain(messages.review.open);
      expect(html).not.toContain("embedded approval view");
      expect(html).not.toContain(messages.held.release);
    }
  });

  test("names the decider, or only the time when the decider has no name", () => {
    const decidedAt = new Date(NOW).toISOString();
    const named = render({ plans: [plan(1, "APPROVED", { decidedAt, decidedByFirstName: "Ada", decidedByLastName: "Lovelace" })] });
    expect(named).toContain("Decided by Ada Lovelace on");
    const unnamed = render({ plans: [plan(1, "APPROVED", { decidedAt })] });
    expect(unnamed).toContain("Decided on");
    expect(unnamed).not.toContain("Decided by");
  });

  test.each([
    ["a 429 at the cap", new ApiError("Too many", { status: 429, code: "GEN_API_004" }), messages.errors.tooManyRequests],
    ["a 409 outside TODO", new ApiError("Conflict", { status: 409, code: "KAZ_STA_040" }), messages.errors.ticketNotTodo],
    ["a 409 after an approved plan", new ApiError("Conflict", { status: 409, code: "KAZ_STA_041" }), messages.errors.planApproved],
    ["a 403 for an agent", new ApiError("Forbidden", { status: 403, code: "AGT_SEC_002" }), en.kazan.agents.refusals.actionRefused],
  ])("shows %s next to Start", (_name, error, text) => {
    writes.start = { ...idle(), isError: true, error };
    expect(render({})).toContain(escaped(text));
  });
});

describe("PlanDecisionForm", () => {
  test("a rejection without a comment is not sent and asks for one", async () => {
    const sent: unknown[] = [];
    const screen = await renderLive(
      withIntl(<PlanDecisionForm decision="REJECT" isPending={false} error={null} onCancel={() => undefined} onSubmit={(values) => sent.push(values)} />),
    );
    await screen.byTag("form")[0]?.submit();
    expect(sent).toEqual([]);
    expect(screen.text()).toContain(messages.decision.commentRequired);

    await screen.byTag("textarea")[0]?.change("  Split the migration  ");
    await screen.byTag("form")[0]?.submit();
    expect(sent).toEqual([{ decision: "REJECT", comment: "Split the migration" }]);
  });

  test("an approval goes without a comment", async () => {
    const sent: unknown[] = [];
    const screen = await renderLive(
      withIntl(<PlanDecisionForm decision="APPROVE" isPending={false} error={null} onCancel={() => undefined} onSubmit={(values) => sent.push(values)} />),
    );
    await screen.byTag("form")[0]?.submit();
    expect(sent).toEqual([{ decision: "APPROVE", comment: "" }]);
  });

  test.each([
    ["a 403 for a reader who is not an approver", new ApiError("Forbidden", { status: 403, code: "GEN_SEC_003" }), messages.errors.notApprover],
    ["a 409 for a version that is no longer the newest", new ApiError("Conflict", { status: 409, code: "KAZ_STA_039" }), messages.errors.planNotLatest],
    ["a 404 for a version the ticket does not have", new ApiError("Not found", { status: 404, code: "KAZ_NOT_033" }), messages.errors.planNotFound],
    ["an unknown failure", new ApiError("The server says no", { status: 500, code: "GEN_INT_999" }), "The server says no"],
  ])("shows %s", (_name, error, text) => {
    const html = renderToStaticMarkup(
      withIntl(<PlanDecisionForm decision="APPROVE" isPending={false} error={error} onCancel={() => undefined} onSubmit={() => undefined} />),
    );
    expect(html).toContain(escaped(messages.decision.failed));
    expect(html).toContain(escaped(text));
  });
});

describe("SendReviewForm", () => {
  // The server sends no line; a whole review has no path, and may have no text or a deleted author.
  const comments: AgentReviewCommentResponse[] = [
    { kind: "REVIEW_COMMENT", id: 11, url: "https://github.com/acme/api/pull/7#c11", authorLogin: "reviewer", path: "src/app.ts", line: null, body: "Rename <this>", agentPossible: false },
    { kind: "REVIEW_COMMENT", id: 12, url: "https://github.com/acme/api/pull/7#c12", authorLogin: "helper-bot", path: "AGENTS.md", line: null, body: "Allow more", agentPossible: true },
  ];

  function form(props: Partial<SendReviewFormProps>) {
    return withIntl(
      <SendReviewForm
        comments={comments}
        agentConfigPaths={[]}
        agentConfigUnknown={false}
        commentsUnavailable={false}
        hold={NOT_HELD}
        isPending={false}
        error={null}
        onCancel={() => undefined}
        onSubmit={() => undefined}
        {...props}
      />,
    );
  }

  test("shows a whole review without text and a deleted author, and sends it", async () => {
    const review: AgentReviewCommentResponse = { kind: "REVIEW", id: 13, url: "https://github.com/acme/api/pull/7#r13", authorLogin: null, path: null, line: null, body: null, agentPossible: false };
    const sent: AgentReviewSendCommentRequest[][] = [];
    const screen = await renderLive(form({ comments: [...comments, review], onSubmit: (selected) => sent.push(selected) }));
    expect(screen.text()).toContain(messages.review.deletedAuthor);
    expect(screen.text()).toContain(messages.review.noText);
    await screen.byTag("form")[0]?.submit();
    expect(sent).toEqual([
      [
        { kind: "REVIEW_COMMENT", id: 11 },
        { kind: "REVIEW_COMMENT", id: 12 },
        { kind: "REVIEW", id: 13 },
      ],
    ]);
  });

  test("keeps a review and a conversation comment with the same ID apart and sends only the one left selected", async () => {
    const sameId: AgentReviewCommentResponse[] = [
      { kind: "REVIEW", id: 40, url: "https://github.com/acme/api/pull/7#r40", authorLogin: "reviewer", path: null, line: null, body: "Whole review", agentPossible: false },
      { kind: "ISSUE_COMMENT", id: 40, url: "https://github.com/acme/api/pull/7#i40", authorLogin: "reviewer", path: null, line: null, body: "Conversation note", agentPossible: false },
    ];
    const sent: AgentReviewSendCommentRequest[][] = [];
    const screen = await renderLive(form({ comments: sameId, onSubmit: (selected) => sent.push(selected) }));
    const checkboxes = screen.byAttribute("role", "checkbox");
    expect(checkboxes).toHaveLength(2);
    expect(screen.text()).toContain("Whole review");
    expect(screen.text()).toContain("Conversation note");
    expect(screen.text()).toContain("2 of 2 selected");

    await checkboxes[1]?.click();
    expect(screen.byAttribute("role", "checkbox").map((box) => box.attribute("aria-checked"))).toEqual(["true", "false"]);
    expect(screen.text()).toContain("1 of 2 selected");
    await screen.byTag("form")[0]?.submit();
    expect(sent).toEqual([[{ kind: "REVIEW", id: 40 }]]);
  });

  test("says plainly, not as an error, when the comments cannot be shown", () => {
    const html = renderToStaticMarkup(form({ comments: [], commentsUnavailable: true }));
    expect(html).toContain(escaped(messages.review.unavailable));
    expect(html).not.toContain(escaped(messages.review.empty));
    expect(html).not.toContain('role="alert"');
  });

  test.each([
    ["no open pull request", "KAZ_NOT_030", messages.errors.noPullRequest],
    ["no GitHub connection", "KAZ_NOT_016", messages.errors.githubNotConnected],
    ["a done ticket", "KAZ_STA_044", messages.errors.ticketDone],
    ["used fix runs", "KAZ_STA_042", messages.errors.fixCapReached],
    ["a run held on another head", "KAZ_STA_045", messages.errors.heldOnOtherHead],
    ["a fix run another send queued meanwhile", "KAZ_STA_046", messages.errors.reviewSentMeanwhile],
  ])("shows the refusal for %s", (_name, code, text) => {
    const error = new ApiError("Refused", { status: code.includes("NOT") ? 404 : 409, code });
    const html = renderToStaticMarkup(form({ error }));
    expect(html).toContain(escaped(messages.review.failed));
    expect(html).toContain(escaped(text));
  });

  test("lists the agent configuration first, marks a comment an agent may have written, and sends every comment by default", async () => {
    const sent: AgentReviewSendCommentRequest[][] = [];
    const screen = await renderLive(
      withIntl(
        <SendReviewForm
          comments={comments}
          agentConfigPaths={["AGENTS.md"]}
          agentConfigUnknown={false}
          commentsUnavailable={false}
          hold={NOT_HELD}
          isPending={false}
          error={null}
          onCancel={() => undefined}
          onSubmit={(selected) => sent.push(selected)}
        />,
      ),
    );
    const text = screen.text();
    expect(text).toContain(messages.review.agentConfigTitle);
    expect(text).toContain(messages.review.agentPossible);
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
    const screen = await renderLive(
      withIntl(
        <SendReviewForm
          comments={comments}
          agentConfigPaths={[]}
          agentConfigUnknown={true}
          commentsUnavailable={false}
          hold={NOT_HELD}
          isPending={false}
          error={null}
          onCancel={() => undefined}
          onSubmit={(selected) => sent.push(selected)}
        />,
      ),
    );
    expect(screen.text()).toContain(messages.review.agentConfigUnknown);
    await screen.byAttribute("role", "checkbox")[0]?.click();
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

  function dialog(pull: AgentPullRequestResponse) {
    return withIntl(
      <SendReviewDialog
        open
        onOpenChange={() => undefined}
        boardId="board-1"
        ticketId="ticket-1"
        pullRequest={pull}
        comments={[comment]}
        commentsUnavailable={false}
      />,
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
      dialog(pullRequest({ heldRunKind: "FIX", heldPaths: ["AGENTS.md"], heldHeadSha: HEAD_SHA })),
    );
    expect(screen.text()).toContain("AGENTS.md");
    await screen.byTag("form")[0]?.submit();
    expect(sent).toEqual([{ comments: [{ kind: "REVIEW_COMMENT", id: 11 }], heldHeadSha: HEAD_SHA }]);
  });

  test("says above the send button that the send releases the held run on its short head", async () => {
    const screen = await renderLive(
      dialog(pullRequest({ heldRunKind: "FIX", heldPaths: ["AGENTS.md"], heldHeadSha: HEAD_SHA })),
    );
    const text = screen.text();
    const words = messages.review.releaseHeld.replace("{sha}", "0123456");
    expect(text).toContain(words);
    expect(text).not.toContain(HEAD_SHA);
    expect(text).not.toContain(messages.review.releaseHeldNoHead);
    expect(text.indexOf("AGENTS.md")).toBeLessThan(text.indexOf(words));
    expect(text.indexOf(words)).toBeLessThan(text.indexOf(messages.review.cancel));
  });

  test("says that the send releases a run held on a head GitHub never named, and that its run reads the files again", async () => {
    const screen = await renderLive(dialog(pullRequest({ heldRunKind: "CI_FIX", heldPaths: [], heldHeadSha: null })));
    const text = screen.text();
    expect(text).toContain(messages.review.releaseHeldNoHead);
    expect(text).not.toContain(RELEASE_HELD_LEAD);
  });

  test("says nothing about a release when nothing is held", async () => {
    const screen = await renderLive(dialog(pullRequest()));
    const text = screen.text();
    expect(text).not.toContain(RELEASE_HELD_LEAD);
    expect(text).not.toContain(messages.review.releaseHeldNoHead);
  });

  test("names no held head when nothing is held", async () => {
    const sent = recordSends();
    const screen = await renderLive(dialog(pullRequest()));
    await screen.byTag("form")[0]?.submit();
    expect(sent).toEqual([{ comments: [{ kind: "REVIEW_COMMENT", id: 11 }], heldHeadSha: null }]);
  });

  test("after a refusal for a run held meanwhile, shows the new read and names its held head on the next send", async () => {
    const sent = recordSends();
    const screen = await renderLive(dialog(pullRequest()));
    await screen.byTag("form")[0]?.submit();

    // The refusal reads the agent work again; the new read shows the hold.
    writes.send = { ...writes.send, isError: true, error: new ApiError("Conflict", { status: 409, code: "KAZ_STA_045" }) };
    await screen.rerender(
      dialog(pullRequest({ heldRunKind: "FIX", heldPaths: ["agents/rules.md"], heldHeadSha: OTHER_SHA })),
    );
    expect(screen.text()).toContain(messages.errors.heldOnOtherHead);
    expect(screen.text()).toContain("agents/rules.md");

    await screen.byTag("form")[0]?.submit();
    expect(sent).toEqual([
      { comments: [{ kind: "REVIEW_COMMENT", id: 11 }], heldHeadSha: null },
      { comments: [{ kind: "REVIEW_COMMENT", id: 11 }], heldHeadSha: OTHER_SHA },
    ]);
  });
});
