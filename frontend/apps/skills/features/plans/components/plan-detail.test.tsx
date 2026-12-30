import { afterAll, describe, expect, mock, test } from "bun:test";
import { NextIntlClientProvider, createTranslator, type Messages } from "next-intl";
import type { ReactElement } from "react";
import { renderToStaticMarkup } from "react-dom/server";

import sharedMessages from "@oba/shared/locales/en";
import appMessages from "@/locales/en.json";
import { SkillsApiError } from "@/lib/api/errors";
import type { OrganizationRole } from "@/lib/identity/schemas";
import { hasRole } from "@/lib/identity/schemas";

import type { PlanDetailResponse, PlanFeedbackResponse } from "../schemas";

// The detail reads the plan and its version through the plan hooks and the
// user from the identity; those reads are replaced, the rendering is real.
let plan: PlanDetailResponse;
const me = "user-me";
let role: OrganizationRole = "MEMBER";

const CONTENT = `**Goal**: Show plans.
**Steps**:
1. Edit \`features/plans/components/plan-detail.tsx\`.
**Verification**: \`bun test\` passes.
`;

let content = CONTENT;

const FEEDBACK: PlanFeedbackResponse[] = [
  {
    id: "f-1",
    versionNumber: 1,
    reviewer: { id: "user-bob", name: "Bob" },
    decision: "REQUEST_CHANGES",
    comment: "Name the tests.",
    lineStart: 2,
    lineEnd: 3,
    quote: "**Steps**:",
    createdAt: "2026-10-25T09:00:00Z",
    deliveredAt: "2026-10-25T09:05:00Z",
    deliveredSessionId: "sess-abcdef123",
  },
  {
    id: "f-2",
    versionNumber: 2,
    reviewer: { id: me, name: "Me" },
    decision: "COMMENT",
    comment: "<b>not markup</b>",
    lineStart: null,
    lineEnd: null,
    quote: null,
    createdAt: "2026-10-25T10:00:00Z",
    deliveredAt: null,
    deliveredSessionId: null,
  },
];

const PLAN: PlanDetailResponse = {
  id: "p-1",
  kind: "SESSION",
  title: "Show plans",
  path: null,
  repository: { id: "r-1", name: "village" },
  pack: null,
  user: { id: "a-1", name: "Ada" },
  reviewState: "OPEN",
  latestVersionNumber: 2,
  openFeedbackCount: 1,
  lastChangedAt: "2026-10-25T10:00:00Z",
  feature: null,
  latestSession: { sessionId: "sess-latest99", title: null, ended: false, branch: "main" },
  versions: [
    {
      number: 1,
      source: "PLAN_MODE",
      sessionId: "sess-1",
      capturedAt: "2026-10-25T08:00:00Z",
      lineCount: 4,
    },
    {
      number: 2,
      source: "MESSAGE",
      sessionId: "sess-1",
      capturedAt: "2026-10-25T09:30:00Z",
      lineCount: 4,
    },
  ],
  feedback: FEEDBACK,
  handoffs: [],
  planningHandoffPath: null,
  canApprove: false,
  chatInputs: [],
};

const answer = (data: unknown) => ({
  data: { success: true, data },
  error: null,
  refetch: async () => undefined,
});

// Copies, not the namespaces: mock.module rewrites a loaded module in place, so the
// afterAll restore would otherwise put the mocks back for the files that run later.
const actualIdentity = { ...(await import("@/lib/identity/identity-context")) };
const actualPlans = { ...(await import("../hooks/use-plans")) };

const mutation = { isPending: false, mutateAsync: async () => ({}) };

mock.module("@/lib/identity/identity-context", () => ({
  ...actualIdentity,
  useIdentity: () => ({
    me: { id: me },
    organization: { organizationId: "org-1", name: "Korur", role },
    switchOrganization: () => undefined,
    can: (required: OrganizationRole) => hasRole(role, required),
  }),
}));
mock.module("../hooks/use-plans", () => ({
  ...actualPlans,
  usePlan: () => answer(plan),
  usePlanVersion: () => answer({ number: 2, content }),
  usePlanDiff: () => answer({ number: 2, diff: "" }),
  useGiveFeedback: () => mutation,
  useWithdrawFeedback: () => mutation,
}));

afterAll(() => {
  mock.module("@/lib/identity/identity-context", () => actualIdentity);
  mock.module("../hooks/use-plans", () => actualPlans);
});

const { PlanDetail, planningHandoff } = await import("./plan-detail");
const { PlanDocument } = await import("./plan-document");
const { PlanFeedbackForm } = await import("./plan-feedback-form");
const { agentDecisionNote, feedbackDecisions, mayWithdraw, planRefusalText } =
  await import("./plan-detail-data");

const messages = { ...sharedMessages, ...appMessages };

// The real English messages, so each refusal and note is checked as a reader sees it.
const planMessages: Messages = appMessages;
const t = createTranslator({ locale: "en", messages: planMessages, namespace: "plans" });
const tApi = createTranslator({ locale: "en", messages: planMessages, namespace: "apiErrors" });

/** A static render inside the app's real English messages, as its provider gives them. */
function markup(node: ReactElement): string {
  return renderToStaticMarkup(
    <NextIntlClientProvider locale="en" messages={messages} timeZone="UTC">
      {node}
    </NextIntlClientProvider>
  );
}

function render(value: PlanDetailResponse) {
  plan = value;
  return markup(<PlanDetail planId={value.id} />);
}

const button = (label: string) => new RegExp(`<button[^>]*>${label}</button>`);

describe("Approve and canApprove", () => {
  test("Approve is hidden without canApprove", () => {
    const html = render({ ...PLAN, canApprove: false });
    expect(html).not.toMatch(button("Approve"));
    expect(html).toMatch(button("Request changes"));
    expect(html).toMatch(button("Comment"));
  });

  test("Approve shows with canApprove", () => {
    expect(render({ ...PLAN, canApprove: true })).toMatch(button("Approve"));
  });

  /**
   * For a session plan, an older version offers only Comment even to a reader who may approve, while the latest version offers Request changes and Comment, and Approve only to a reader who may approve. The rendered form of an older version has no Approve or Request changes button and shows the line range.
   */
  test("an older version takes only a comment", () => {
    expect(feedbackDecisions("SESSION", true, false)).toEqual(["COMMENT"]);
    expect(feedbackDecisions("SESSION", false, true)).toEqual(["REQUEST_CHANGES", "COMMENT"]);
    expect(feedbackDecisions("SESSION", true, true)).toEqual([
      "REQUEST_CHANGES",
      "COMMENT",
      "APPROVE",
    ]);
    const html = markup(
      <PlanFeedbackForm
        planId="p-1"
        kind="SESSION"
        versionNumber={1}
        isLatestVersion={false}
        canApprove
        range={{ start: 4, end: 6 }}
      />
    );
    expect(html).not.toMatch(button("Approve"));
    expect(html).not.toMatch(button("Request changes"));
    expect(html).toContain("Lines 4 to 6 of version 1");
  });
});

describe("PlanDetail", () => {
  test("shows the header, the outline of the latest version and the feedback", () => {
    const html = render(PLAN);
    expect(html).toContain("Show plans");
    expect(html).toContain("Session plan");
    expect(html).toContain("Version 2 · Chat message");
    // Sessions are named by their title, never by a cut Claude Code id.
    expect(html).toContain(
      '>Untitled session</a> <span class="text-muted-foreground">(not ended)</span>'
    );
    expect(html).not.toContain(">sess-lat<");
    expect(html).not.toContain(">sess-abc<");
    expect(html).toContain("features/plans/components/plan-detail.tsx");
    expect(html).toContain('aria-label="Verification"');
    // The plan has no Risks section, so the outline leaves it out instead of marking it empty.
    expect(html).not.toContain('aria-label="Risks"');
    expect(html).not.toContain("Not in this plan");
    expect(html).toContain("Name the tests.");
  });

  /** A reviewer that is an agent opens its runs; a person opens their sessions. */
  test("an agent reviewer links to the agent's runs", () => {
    const first = FEEDBACK[0];
    if (first === undefined) throw new Error("the fixture holds feedback");
    const html = render({
      ...PLAN,
      feedback: [
        { ...first, reviewer: { id: "agent-1", name: "review-agent", userKind: "AGENT" } },
      ],
    });
    expect(html).toContain('href="/runs?agentUserId=agent-1"');
    expect(render(PLAN)).toContain('href="/?userId=user-bob"');
  });

  test("feedback of another version is marked with it, and delivery is spelled out", () => {
    const html = render(PLAN);
    expect(html).toContain("on version 1");
    expect(html).toContain("Delivered to");
    expect(html).toContain("sess-abc");
    expect(html).toContain("Waiting for the session");
    expect(html).toContain("Lines 2 to 3");
  });

  test("only the reviewer's own pending feedback can be withdrawn", () => {
    const html = render(PLAN);
    expect(html.match(/>Withdraw</g)).toHaveLength(1);
  });

  test("plan text is shown as text, never as markup", () => {
    const html = render(PLAN);
    expect(html).toContain("&lt;b&gt;not markup&lt;/b&gt;");
    expect(html).not.toContain("<b>not markup</b>");
  });

  /** Characters that hide or reorder text cannot disguise a plan: the detail page and the document show each one as a visible marker. */
  test("bidi, tag, zero-width and control characters in the plan show as markers", () => {
    content = "**Goal**: Show\u202E plans\u{E0041}\u200B now\u001B.\n**Steps**:\n1. Edit it.\n";
    try {
      const markers = "Show⟨U+202E⟩ plans⟨U+E0041⟩⟨U+200B⟩ now⟨U+001B⟩.";
      expect(render(PLAN)).toContain(markers);
      const document = markup(<PlanDocument content={content} renderForm={() => null} />);
      expect(document).toContain(`>Goal</strong>: ${markers}`);
    } finally {
      content = CONTENT;
    }
  });

  test("a spec names its planning handoff in the side panel", () => {
    const html = render({
      ...PLAN,
      kind: "SPEC",
      path: "docs/private/plans/skills/04_SKILLS_PLANS.md",
      feature: "skills-plans",
      planningHandoffPath: "skills-plans/planning.md",
      handoffs: [
        {
          path: "skills-plans/planning.md",
          status: "DONE",
          unitNumber: null,
          content:
            "# Handoff: skills-plans / planning\n\n**Status:** DONE\n\n## Next step\n\nRun unit 1.\n\n## Open questions and items\n\nConfirm assumption 4.\n",
        },
      ],
    });
    expect(html).toContain("Planning handoff");
    expect(html).toContain("Run unit 1.");
    expect(html).toContain("Confirm assumption 4.");
  });

  test("a planning handoff path without a loaded handoff shows no panel", () => {
    expect(planningHandoff({ ...PLAN, planningHandoffPath: "x/planning.md" })).toBeNull();
  });
});

describe("a session the viewer may not read", () => {
  const SPEC: PlanDetailResponse = {
    ...PLAN,
    kind: "SPEC",
    path: "docs/plans/x/SPEC.md",
    feature: "x",
  };
  const NOTE = "Only handoffs written in your own sessions or your agents";

  test("a null latest session reads Not available, and an unnamed version session is not available", () => {
    const html = render({
      ...PLAN,
      latestSession: null,
      versions: [
        {
          number: 1,
          source: "MESSAGE",
          sessionId: null,
          capturedAt: "2026-10-25T08:00:00Z",
          lineCount: 4,
        },
      ],
      latestVersionNumber: 1,
    });
    expect(html).toContain("Not available");
    expect(html).toContain("session not available");
  });

  test("a MEMBER sees the own-handoffs note on a SPEC plan", () => {
    role = "MEMBER";
    expect(render(SPEC)).toContain(NOTE);
  });

  test("an ADMIN does not see the note", () => {
    role = "ADMIN";
    try {
      expect(render(SPEC)).not.toContain(NOTE);
    } finally {
      role = "MEMBER";
    }
  });

  test("a MEMBER does not see the note on a session plan", () => {
    role = "MEMBER";
    expect(render(PLAN)).not.toContain(NOTE);
  });
});

describe("planRefusalText", () => {
  /**
   * The session plan refusal codes (stale version, already delivered, wrong role) show their plain-words text for feedback and for withdrawing.
   */
  test("the plan codes read in plain words", () => {
    const stale = new SkillsApiError("conflict", 409, "SKL_PLN_001");
    expect(planRefusalText(t, tApi, stale, "feedback", "SESSION")).toContain(
      "A newer version of this plan exists."
    );
    const delivered = new SkillsApiError("conflict", 409, "SKL_PLN_003");
    expect(planRefusalText(t, tApi, delivered, "withdraw", "SESSION")).toContain(
      "already reached a session"
    );
    const role = new SkillsApiError("forbidden", 403, "GEN_SEC_003");
    expect(planRefusalText(t, tApi, role, "feedback", "SESSION")).toBe(
      "Only the user who wrote the plan, an admin or an owner can approve it."
    );
    expect(planRefusalText(t, tApi, role, "withdraw", "SESSION")).toBe(
      "You can withdraw only your own feedback."
    );
  });

  /**
   * A refusal with an unknown code shows the server's own message.
   */
  test("an unknown refusal keeps the server's message", () => {
    expect(
      planRefusalText(t, tApi, new SkillsApiError("Boom", 500, null), "feedback", "SESSION")
    ).toBe("Boom");
  });
});

describe("agent plans", () => {
  const AGENT_PLAN: PlanDetailResponse = {
    ...PLAN,
    kind: "AGENT",
    ticketId: "ticket-0123456789",
    feedback: [],
  };

  /**
   * For an agent plan, a reader who may not approve is offered only Comment, because both decisions queue an agent run.
   */
  test("a reader who may not approve gets only a comment, since both decisions queue a run", () => {
    expect(feedbackDecisions("AGENT", false, true)).toEqual(["COMMENT"]);
    expect(feedbackDecisions("AGENT", true, true)).toEqual([
      "REQUEST_CHANGES",
      "COMMENT",
      "APPROVE",
    ]);
    expect(feedbackDecisions("AGENT", true, false)).toEqual(["COMMENT"]);
  });

  /**
   * For an agent plan a decision cannot be withdrawn, while the reviewer's own comment can, and a session plan decision can still be withdrawn.
   */
  test("a decision queued a run and stays; the reviewer's own comment can still be withdrawn", () => {
    const decision = { ...(FEEDBACK[1] as PlanFeedbackResponse), decision: "APPROVE" as const };
    expect(mayWithdraw(decision, me, "AGENT")).toBe(false);
    expect(mayWithdraw(FEEDBACK[1] as PlanFeedbackResponse, me, "AGENT")).toBe(true);
    expect(mayWithdraw(decision, me, "SESSION")).toBe(true);
  });

  /**
   * The agent plan note says why no decision is offered to a reader who may not approve, says the run is queued once approved, and is empty for an approver and for other plan kinds.
   */
  test("says why no decision is offered, and nothing on other kinds or to an approver", () => {
    expect(agentDecisionNote(t, AGENT_PLAN)).toContain("Only an admin or owner");
    expect(agentDecisionNote(t, { ...AGENT_PLAN, reviewState: "APPROVED" })).toContain(
      "its agent run is queued"
    );
    expect(agentDecisionNote(t, { ...AGENT_PLAN, canApprove: true })).toBeNull();
    expect(agentDecisionNote(t, PLAN)).toBeNull();
  });

  /**
   * The agent plan detail names its ticket instead of a latest session, and offers Comment but not Request changes.
   */
  test("the detail names the ticket instead of a session and offers no decision", () => {
    const html = render(AGENT_PLAN);
    expect(html).toContain("Agent plan");
    expect(html).toContain("ticket-0");
    expect(html).not.toContain("Latest session");
    expect(html).not.toMatch(button("Request changes"));
    expect(html).toMatch(button("Comment"));
  });

  /**
   * With the ticket's key and board, the agent plan detail shows the key and links it to the
   * ticket's runs page.
   */
  test("the detail links the ticket's key to its runs page", () => {
    const html = render({ ...AGENT_PLAN, ticketKey: "KZN-12", ticketBoardId: "board-1" });
    expect(html).toContain('href="/runs/boards/board-1/tickets/ticket-0123456789"');
    expect(html).toContain(">KZN-12<");
  });

  /** The ticket's chat input shows its author and words, markup in the words stays text, and none shows nothing. */
  test("chat input shows who asked and their words, never their markup", () => {
    const html = render({
      ...AGENT_PLAN,
      chatInputs: [
        {
          authorName: "Ada Lovelace",
          text: "<img src=x onerror=alert(1)> **Use** BillingHelper",
          givenAt: "2026-12-09T09:15:00Z",
        },
      ],
    });
    expect(html).toContain("Chat input from Updates");
    expect(html).toContain("Ada Lovelace");
    expect(html).toContain("&lt;img src=x onerror=alert(1)&gt; **Use** BillingHelper");
    expect(html).not.toContain("<img");
    expect(html).not.toContain("<strong>Use</strong>");
    expect(render(AGENT_PLAN)).not.toContain("Chat input from Updates");
  });

  /**
   * The agent plan refusal codes (already decided, run queued) and the role refusal show their plain-words text.
   */
  test("the agent plan codes and the role refusal read in plain words", () => {
    const decided = new SkillsApiError("conflict", 409, "SKL_PLN_005");
    expect(planRefusalText(t, tApi, decided, "feedback", "AGENT")).toContain(
      "already approved or sent back"
    );
    const queued = new SkillsApiError("conflict", 409, "SKL_PLN_006");
    expect(planRefusalText(t, tApi, queued, "withdraw", "AGENT")).toContain("queued an agent run");
    const role = new SkillsApiError("forbidden", 403, "GEN_SEC_003");
    expect(planRefusalText(t, tApi, role, "feedback", "AGENT")).toContain(
      "other than the plan's agent"
    );
  });
});
