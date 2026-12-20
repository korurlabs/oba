import { describe, expect, test } from "bun:test";
import { createTranslator, type Messages } from "next-intl";

import en from "@/locales/en.json";

import {
  LESSON_LIMITS,
  createLessonDecisionRequestSchema,
  createLessonRequestSchema,
  lessonDetailResponseSchema,
  lessonFiltersResponseSchema,
  lessonListResponseSchema,
  lessonQueryRequestSchema,
  type LessonDetailResponse,
  type LessonEvidenceResponse,
  type LessonListResponse,
} from ".";

// The forms' schemas, built with the real English messages so each refusal is
// checked as the form shows it.
const messages: Messages = en;
const t = createTranslator({ locale: "en", messages, namespace: "lessons" });
const lessonRequestSchema = createLessonRequestSchema(t);
const lessonDecisionRequestSchema = createLessonDecisionRequestSchema(t);

const ROW: LessonListResponse = {
  id: "l-1",
  title: "Run Flyway first",
  body: "Apply the migration before the tests.",
  repository: { id: "r-1", name: "village" },
  user: { id: "u-1", name: "Ada" },
  claudeSessionId: "sess-1",
  session: { id: "s-1", sessionId: "sess-1", title: "Fix tests" },
  createdAt: "2026-10-25T09:00:00Z",
  updatedAt: "2026-10-25T09:00:00Z",
  canEdit: true,
  status: "APPROVED",
  decidedBy: { id: "u-2", name: "Grace" },
  decidedAt: "2026-10-26T09:00:00Z",
  decisionReason: null,
  recurrences: 2,
  canDecide: false,
};

const EVIDENCE: LessonEvidenceResponse = {
  id: "e-1",
  kind: "RECURRENCE",
  source: "PR_REVIEW",
  url: "https://github.com/acme/app/pull/7",
  excerpt: "Flyway ran after the tests again.",
  user: { id: "u-1", name: "Ada" },
  claudeSessionId: null,
  createdAt: "2026-10-27T09:00:00Z",
};

describe("lesson query", () => {
  test("every field is optional", () => {
    expect(lessonQueryRequestSchema.parse({})).toEqual({});
  });

  test("the page starts at 1 and the amount is 1 to 100", () => {
    expect(lessonQueryRequestSchema.safeParse({ page: 0 }).success).toBe(false);
    expect(lessonQueryRequestSchema.safeParse({ amount: 0 }).success).toBe(false);
    expect(
      lessonQueryRequestSchema.safeParse({ amount: LESSON_LIMITS.pageSizeMax + 1 }).success
    ).toBe(false);
    expect(
      lessonQueryRequestSchema.safeParse({ page: 1, amount: LESSON_LIMITS.pageSizeMax }).success
    ).toBe(true);
  });

  test("the search holds at most 200 characters; organizationWide is a boolean", () => {
    expect(
      lessonQueryRequestSchema.safeParse({ search: "x".repeat(LESSON_LIMITS.searchMax) }).success
    ).toBe(true);
    expect(
      lessonQueryRequestSchema.safeParse({ search: "x".repeat(LESSON_LIMITS.searchMax + 1) })
        .success
    ).toBe(false);
    expect(lessonQueryRequestSchema.safeParse({ organizationWide: "true" }).success).toBe(false);
    expect(lessonQueryRequestSchema.parse({ organizationWide: true })).toEqual({
      organizationWide: true,
    });
  });

  test("the status is one of the four", () => {
    expect(lessonQueryRequestSchema.parse({ status: "PROPOSED" })).toEqual({ status: "PROPOSED" });
    expect(lessonQueryRequestSchema.safeParse({ status: "OPEN" }).success).toBe(false);
  });
});

describe("lesson decision", () => {
  test("approve takes no reason; a blank one is left out and a given one trimmed", () => {
    expect(lessonDecisionRequestSchema.parse({ decision: "APPROVE" })).toEqual({
      decision: "APPROVE",
    });
    expect(lessonDecisionRequestSchema.parse({ decision: "APPROVE", reason: "  " })).toEqual({
      decision: "APPROVE",
      reason: undefined,
    });
    expect(lessonDecisionRequestSchema.parse({ decision: "APPROVE", reason: " Fine " })).toEqual({
      decision: "APPROVE",
      reason: "Fine",
    });
  });

  test("reject and retire need a reason, with a message for the form", () => {
    const reject = lessonDecisionRequestSchema.safeParse({ decision: "REJECT", reason: " " });
    expect(reject.error?.issues[0]?.message).toBe("Say why the lesson is rejected.");
    const retire = lessonDecisionRequestSchema.safeParse({ decision: "RETIRE" });
    expect(retire.error?.issues[0]?.message).toBe("Say why the lesson is retired.");
    expect(lessonDecisionRequestSchema.parse({ decision: "RETIRE", reason: "Obsolete" })).toEqual({
      decision: "RETIRE",
      reason: "Obsolete",
    });
  });

  test("a reason holds at most 500 characters; an unknown decision is refused", () => {
    const max = "x".repeat(LESSON_LIMITS.reasonMax);
    expect(lessonDecisionRequestSchema.safeParse({ decision: "REJECT", reason: max }).success).toBe(
      true
    );
    const long = lessonDecisionRequestSchema.safeParse({ decision: "REJECT", reason: max + "x" });
    expect(long.error?.issues[0]?.message).toBe("A reason has at most 500 characters.");
    expect(lessonDecisionRequestSchema.safeParse({ decision: "KEEP" }).success).toBe(false);
  });
});

describe("lesson request", () => {
  test("title and text are trimmed", () => {
    expect(
      lessonRequestSchema.parse({ title: "  Rule  ", body: " Text \n", repositoryId: "r-1" })
    ).toEqual({ title: "Rule", body: "Text", repositoryId: "r-1" });
  });

  test("a blank title or text is refused with a message for the form", () => {
    const title = lessonRequestSchema.safeParse({ title: "  ", body: "x", repositoryId: null });
    expect(title.success).toBe(false);
    expect(title.error?.issues[0]?.message).toBe("Enter a title.");
    const body = lessonRequestSchema.safeParse({ title: "x", body: "", repositoryId: null });
    expect(body.error?.issues[0]?.message).toBe("Enter the text.");
  });

  test("the title holds at most 300 characters and the text at most 4000", () => {
    const ok = {
      title: "x".repeat(LESSON_LIMITS.titleMax),
      body: "x".repeat(LESSON_LIMITS.bodyMax),
    };
    expect(lessonRequestSchema.safeParse({ ...ok, repositoryId: null }).success).toBe(true);
    const longTitle = lessonRequestSchema.safeParse({
      ...ok,
      title: ok.title + "x",
      repositoryId: null,
    });
    expect(longTitle.error?.issues[0]?.message).toBe("A title has at most 300 characters.");
    const longBody = lessonRequestSchema.safeParse({
      ...ok,
      body: ok.body + "x",
      repositoryId: null,
    });
    expect(longBody.error?.issues[0]?.message).toBe("The text has at most 4000 characters.");
  });

  test("the repository is stated: null for the whole organization, never left out", () => {
    expect(
      lessonRequestSchema.safeParse({ title: "a", body: "b", repositoryId: null }).success
    ).toBe(true);
    expect(lessonRequestSchema.safeParse({ title: "a", body: "b" }).success).toBe(false);
  });
});

describe("lesson responses", () => {
  test("a row with a session and a repository parses", () => {
    expect(lessonListResponseSchema.parse(ROW)).toEqual(ROW);
  });

  test("a lesson of the whole organization has no repository, session or session id", () => {
    const row = {
      ...ROW,
      repository: null,
      session: null,
      claudeSessionId: null,
      user: { id: "u-2", name: null },
    };
    expect(lessonListResponseSchema.parse(row)).toEqual(row);
    const { repository, session, claudeSessionId, ...bare } = row;
    void repository;
    void session;
    void claudeSessionId;
    expect(lessonListResponseSchema.safeParse(bare).success).toBe(true);
  });

  test("a row without canEdit or with a wrong type is refused", () => {
    const { canEdit, ...withoutCanEdit } = ROW;
    void canEdit;
    expect(lessonListResponseSchema.safeParse(withoutCanEdit).success).toBe(false);
    expect(lessonListResponseSchema.safeParse({ ...ROW, canEdit: "yes" }).success).toBe(false);
  });

  test("a row never decided has no decision fields; status, recurrences and canDecide are required", () => {
    const { decidedBy, decidedAt, decisionReason, ...undecided } = ROW;
    void decidedBy;
    void decidedAt;
    void decisionReason;
    expect(lessonListResponseSchema.safeParse({ ...undecided, status: "PROPOSED" }).success).toBe(
      true
    );
    for (const field of ["status", "recurrences", "canDecide"] as const) {
      const { [field]: dropped, ...without } = ROW;
      void dropped;
      expect(lessonListResponseSchema.safeParse(without).success).toBe(false);
    }
    expect(lessonListResponseSchema.safeParse({ ...ROW, status: "OPEN" }).success).toBe(false);
  });

  test("the detail adds the evidence, newest first, to the fields of a list row", () => {
    const detail: LessonDetailResponse = {
      ...ROW,
      evidence: [EVIDENCE, { ...EVIDENCE, id: "e-0", kind: "PROPOSAL" }],
    };
    expect(lessonDetailResponseSchema.parse(detail)).toEqual(detail);
    expect(lessonDetailResponseSchema.safeParse(ROW).success).toBe(false);
    expect(
      lessonDetailResponseSchema.safeParse({
        ...ROW,
        evidence: [{ ...EVIDENCE, source: "MEMBER" }],
      }).success
    ).toBe(false);
  });

  /**
   * The author, decider and evidence sender name whether each is a person or
   * an agent; a repository or a user no longer known has no kind.
   */
  test("user references name their kind; a repository reference has none", () => {
    const detail: LessonDetailResponse = {
      ...ROW,
      repository: { id: "r-1", name: "village", userKind: null },
      user: { id: "u-1", name: "Builder", userKind: "AGENT" },
      decidedBy: { id: "u-2", name: "Grace", userKind: "HUMAN" },
      evidence: [{ ...EVIDENCE, user: { id: "u-3", name: null, userKind: null } }],
    };
    expect(lessonDetailResponseSchema.parse(detail)).toEqual(detail);
    expect(
      lessonListResponseSchema.safeParse({ ...ROW, user: { id: "u-1", userKind: "ROBOT" } }).success
    ).toBe(false);
  });

  test("the filters hold repositories and users", () => {
    const filters = {
      repositories: [{ id: "r-1", name: "village" }],
      users: [{ id: "u-1", name: "Ada" }],
    };
    expect(lessonFiltersResponseSchema.parse(filters)).toEqual(filters);
    expect(lessonFiltersResponseSchema.safeParse({ repositories: [] }).success).toBe(false);
  });
});
