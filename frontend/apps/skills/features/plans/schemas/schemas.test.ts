import { describe, expect, test } from "bun:test";
import { createTranslator, type Messages } from "next-intl";

import en from "@/locales/en.json";

import {
  PLAN_LIMITS,
  createPlanFeedbackRequestSchema,
  planDetailResponseSchema,
  planListResponseSchema,
  planQueryRequestSchema,
} from ".";

// The schema as the feedback form builds it, with the real English refusals.
const messages: Messages = en;
const planFeedbackRequestSchema = createPlanFeedbackRequestSchema(
  createTranslator({ locale: "en", messages, namespace: "plans" })
);

const LIST_ROW = {
  id: "p-1",
  kind: "SPEC",
  title: "04 Skills plans",
  path: "docs/private/plans/skills/04_SKILLS_PLANS.md",
  repository: { id: "r-1", name: "village" },
  pack: { id: "s-1", name: "skills" },
  user: { id: "a-1", name: "Ada" },
  reviewState: "OPEN",
  latestVersionNumber: 2,
  openFeedbackCount: 1,
  lastChangedAt: "2026-10-25T09:00:00Z",
};

describe("feedback request", () => {
  test("an approval needs no comment; an empty one is left out", () => {
    expect(planFeedbackRequestSchema.parse({ versionNumber: 2, decision: "APPROVE" })).toEqual({
      versionNumber: 2,
      decision: "APPROVE",
    });
    expect(
      planFeedbackRequestSchema.parse({ versionNumber: 2, decision: "APPROVE", comment: "  " })
    ).toEqual({ versionNumber: 2, decision: "APPROVE" });
  });

  test("a change request and a comment need 1 to 4000 characters, trimmed", () => {
    for (const decision of ["REQUEST_CHANGES", "COMMENT"] as const) {
      expect(planFeedbackRequestSchema.safeParse({ versionNumber: 1, decision }).success).toBe(
        false
      );
      expect(
        planFeedbackRequestSchema.safeParse({ versionNumber: 1, decision, comment: " " }).success
      ).toBe(false);
      expect(
        planFeedbackRequestSchema.safeParse({
          versionNumber: 1,
          decision,
          comment: "x".repeat(PLAN_LIMITS.commentMax + 1),
        }).success
      ).toBe(false);
      expect(
        planFeedbackRequestSchema.parse({ versionNumber: 1, decision, comment: " Split it " })
          .comment
      ).toBe("Split it");
    }
  });

  test("a line range has both bounds or none, ending at or after its start", () => {
    const base = { versionNumber: 1, decision: "COMMENT", comment: "Here" } as const;
    expect(planFeedbackRequestSchema.safeParse({ ...base, lineStart: 40 }).success).toBe(false);
    expect(planFeedbackRequestSchema.safeParse({ ...base, lineEnd: 44 }).success).toBe(false);
    expect(
      planFeedbackRequestSchema.safeParse({ ...base, lineStart: 44, lineEnd: 40 }).success
    ).toBe(false);
    expect(planFeedbackRequestSchema.safeParse({ ...base, lineStart: 0, lineEnd: 1 }).success).toBe(
      false
    );
    expect(
      planFeedbackRequestSchema.safeParse({ ...base, lineStart: 40, lineEnd: 40 }).success
    ).toBe(true);
  });

  test("a quote has at most 500 characters", () => {
    const base = { versionNumber: 1, decision: "COMMENT", comment: "Here" } as const;
    expect(
      planFeedbackRequestSchema.safeParse({ ...base, quote: "x".repeat(PLAN_LIMITS.quoteMax) })
        .success
    ).toBe(true);
    expect(
      planFeedbackRequestSchema.safeParse({ ...base, quote: "x".repeat(PLAN_LIMITS.quoteMax + 1) })
        .success
    ).toBe(false);
  });
});

describe("list query", () => {
  test("pages of at most 100 and a search of at most 200", () => {
    expect(planQueryRequestSchema.safeParse({ amount: 100 }).success).toBe(true);
    expect(planQueryRequestSchema.safeParse({ amount: 101 }).success).toBe(false);
    expect(planQueryRequestSchema.safeParse({ search: "x".repeat(201) }).success).toBe(false);
  });
});

describe("responses as built", () => {
  test("a session plan has no path and no pack", () => {
    const row = planListResponseSchema.parse({
      ...LIST_ROW,
      kind: "SESSION",
      path: null,
      pack: null,
    });
    expect(row.path).toBeNull();
    expect(row.pack).toBeNull();
  });

  /**
   * A user or reviewer names whether it is a person or an agent; a repository
   * or pack reference leaves the kind out, and an unknown kind is refused.
   */
  test("a user reference names its kind; a repository reference has none", () => {
    const row = planListResponseSchema.parse({
      ...LIST_ROW,
      repository: { id: "r-1", name: "village", userKind: null },
      user: { id: "a-1", name: "Builder", userKind: "AGENT" },
    });
    expect(row.user.userKind).toBe("AGENT");
    expect(row.repository.userKind).toBeNull();
    expect(planListResponseSchema.parse(LIST_ROW).user.userKind).toBeUndefined();
    expect(
      planListResponseSchema.safeParse({ ...LIST_ROW, user: { id: "a-1", userKind: "ROBOT" } })
        .success
    ).toBe(false);
  });

  test("a reference whose name is no longer known", () => {
    expect(
      planListResponseSchema.parse({ ...LIST_ROW, user: { id: "a-1", name: null } }).user.name
    ).toBeNull();
  });

  test("a plan detail with versions, feedback, handoffs and the caller's permission", () => {
    const detail = planDetailResponseSchema.parse({
      ...LIST_ROW,
      feature: "skills-plans",
      latestSession: { sessionId: "s-1", title: "Plan it", ended: false, branch: "main" },
      versions: [
        {
          number: 1,
          source: "FILE",
          sessionId: "s-1",
          capturedAt: LIST_ROW.lastChangedAt,
          lineCount: 10,
        },
        {
          number: 2,
          source: "FILE",
          sessionId: null,
          capturedAt: LIST_ROW.lastChangedAt,
          lineCount: 12,
        },
      ],
      feedback: [
        {
          id: "f-1",
          versionNumber: 1,
          reviewer: { id: "u-1", name: "Bob" },
          decision: "REQUEST_CHANGES",
          comment: "Split step 3",
          lineStart: 4,
          lineEnd: 5,
          quote: "3. Add",
          createdAt: LIST_ROW.lastChangedAt,
          deliveredAt: null,
          deliveredSessionId: null,
        },
      ],
      handoffs: [
        { path: "skills-plans/planning.md", status: "DONE", unitNumber: null, content: "# Handoff" },
      ],
      planningHandoffPath: "skills-plans/planning.md",
      canApprove: true,
    });
    expect(detail.versions[1]?.sessionId).toBeNull();
    expect(detail.feedback[0]?.deliveredAt).toBeNull();
    expect(detail.canApprove).toBe(true);
  });

  /** The CLOSED review state is accepted in a plan list row and in the list query. */
  test("a plan closed when its session ended parses, in a row and as a list filter", () => {
    expect(planListResponseSchema.parse({ ...LIST_ROW, reviewState: "CLOSED" }).reviewState).toBe(
      "CLOSED"
    );
    expect(planQueryRequestSchema.parse({ reviewState: "CLOSED" })).toEqual({
      reviewState: "CLOSED",
    });
  });

  /** An agent plan's row names its ticket by key and board; the other kinds leave both out. */
  test("an agent plan names its ticket's key and board, the other kinds neither", () => {
    const row = planListResponseSchema.parse({
      ...LIST_ROW,
      kind: "AGENT",
      path: null,
      ticketId: "t-1",
      ticketKey: "KZN-311",
      ticketBoardId: "b-1",
    });
    expect(row.ticketKey).toBe("KZN-311");
    expect(row.ticketBoardId).toBe("b-1");
    const spec = planListResponseSchema.parse(LIST_ROW);
    expect(spec.ticketKey).toBeUndefined();
    expect(spec.ticketBoardId).toBeUndefined();
  });

  test("an unknown review state is refused", () => {
    expect(planListResponseSchema.safeParse({ ...LIST_ROW, reviewState: "REJECTED" }).success).toBe(
      false
    );
  });
});
