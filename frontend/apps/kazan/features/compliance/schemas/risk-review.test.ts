import { describe, expect, test } from "bun:test";
import { ApiError } from "@oba/shared/api/axios";
import type { OrganizationMemberRow } from "@/features/users/schemas";
import { riskFormDefaults } from "../lib/register-forms";
import {
  defaultNextReviewOn,
  followedNextReviewOn,
  reviewFieldError,
  reviewerName,
  ownerFilterOptions,
  reviewerOptions,
  internalAuditorIds,
  riskApprovalFormDefaults,
  riskApprovalFormToRequest,
  riskOwnerOptions,
  riskReviewFormDefaults,
  riskReviewFormToRequest,
} from "../lib/risk-review";
import {
  RISK_APPROVALS,
  RISK_APPROVAL_NOTE_MAX_LENGTH,
  RISK_REVIEW_NOTE_MAX_LENGTH,
  RISK_REVIEW_REVIEWERS_MAX,
  RISK_SORT_BY,
  createRiskApprovalFormSchema,
  createRiskFormSchema,
  createRiskReviewFormSchema,
  riskApprovalCreateRequestSchema,
  riskListParamsSchema,
  riskReviewCreateRequestSchema,
  type RiskFormInput,
  type RiskReviewFormInput,
} from ".";

const t = (key: string) => key;
const TODAY = "2026-12-09";
const USER_ID = "7d1f4a0e-6a3b-4c0e-9a55-2f0c1b8d9e10";
// A seeded id without an RFC 9562 version, which the server accepts.
const SEEDED_ID = "b0000000-0000-0000-0000-000000000001";

function issuesOf(result: {
  success: boolean;
  error?: { issues: { path: PropertyKey[]; message: string }[] };
}) {
  return (result.error?.issues ?? []).map((issue) => `${issue.path.join(".")}:${issue.message}`);
}

function reviewForm(overrides: Partial<RiskReviewFormInput> = {}): RiskReviewFormInput {
  return {
    ...riskReviewFormDefaults(USER_ID, TODAY),
    outcome: "NO_CHANGE",
    note: "Discussed in the ISMS meeting; no change.",
    ...overrides,
  };
}

describe("risk approval and list query", () => {
  test("a risk can be under review, between draft and approved", () => {
    expect(RISK_APPROVALS).toEqual(["DRAFT", "IN_REVIEW", "APPROVED"]);
  });

  test("the list sorts by the next review and filters on an overdue review", () => {
    expect(RISK_SORT_BY).toContain("nextReviewOn");
    const params = { reviewOverdue: true, sortBy: "nextReviewOn", sortDirection: "asc" };
    expect(riskListParamsSchema.safeParse(params).success).toBe(true);
  });
});

describe("risk approval form", () => {
  const schema = createRiskApprovalFormSchema(t, TODAY);

  test("starts without a note and the next review six months after today", () => {
    expect(riskApprovalFormDefaults(TODAY)).toEqual({ nextReviewOn: "2027-06-09", note: "" });
  });

  test("builds the request on the risk's version, a blank note left out", () => {
    const values = schema.parse(riskApprovalFormDefaults(TODAY));
    const request = riskApprovalFormToRequest(values, 4);
    expect(request).toEqual({ nextReviewOn: "2027-06-09", version: 4 });
    expect(riskApprovalCreateRequestSchema.safeParse(request).success).toBe(true);
    const noted = schema.parse({ nextReviewOn: "2027-06-09", note: "  Plan agreed.  " });
    expect(riskApprovalFormToRequest(noted, 4)).toEqual({
      nextReviewOn: "2027-06-09",
      note: "Plan agreed.",
      version: 4,
    });
  });

  test("the next review lies after today and at most 24 months later", () => {
    const form = (nextReviewOn: string) => ({ nextReviewOn, note: "" });
    expect(issuesOf(schema.safeParse(form("")))).toEqual([
      "nextReviewOn:risks.review.errors.nextReviewRequired",
    ]);
    expect(issuesOf(schema.safeParse(form(TODAY)))).toEqual([
      "nextReviewOn:risks.approve.errors.nextReviewNotAfterToday",
    ]);
    expect(schema.safeParse(form("2026-12-10")).success).toBe(true);
    expect(schema.safeParse(form("2028-12-09")).success).toBe(true);
    expect(issuesOf(schema.safeParse(form("2028-12-10")))).toEqual([
      "nextReviewOn:risks.review.errors.nextReviewTooLate",
    ]);
  });

  test("refuses a note over the server's limit", () => {
    const long = "x".repeat(RISK_APPROVAL_NOTE_MAX_LENGTH + 1);
    expect(issuesOf(schema.safeParse({ nextReviewOn: "2027-06-09", note: long }))).toEqual([
      "note:risks.errors.tooLong",
    ]);
  });

  test("the request needs a version and a calendar day", () => {
    const body = { nextReviewOn: "2027-06-09", version: 0 };
    expect(riskApprovalCreateRequestSchema.safeParse({ nextReviewOn: "2027-06-09" }).success).toBe(
      false
    );
    expect(
      riskApprovalCreateRequestSchema.safeParse({ ...body, nextReviewOn: "2027-06-09T00:00:00Z" })
        .success
    ).toBe(false);
  });
});

describe("risk review form", () => {
  const schema = createRiskReviewFormSchema(t, TODAY);

  test("starts today with the current member and the next review six months later", () => {
    expect(riskReviewFormDefaults(USER_ID, TODAY)).toEqual({
      reviewedOn: TODAY,
      outcome: "",
      note: "",
      reviewerIds: [USER_ID],
      nextReviewOn: "2027-06-09",
    });
    expect(riskReviewFormDefaults(undefined, TODAY).reviewerIds).toEqual([]);
    expect(defaultNextReviewOn("2026-08-31")).toBe("2027-02-28");
  });

  test("accepts a complete review and builds its request on the risk's version", () => {
    const values = schema.parse(reviewForm({ note: "  Approved by the CISO.  " }));
    const request = riskReviewFormToRequest(values, 7);
    expect(request).toEqual({
      reviewedOn: TODAY,
      outcome: "NO_CHANGE",
      note: "Approved by the CISO.",
      reviewerIds: [USER_ID],
      nextReviewOn: "2027-06-09",
      version: 7,
    });
    expect(riskReviewCreateRequestSchema.safeParse(request).success).toBe(true);
  });

  test("requires an outcome, a reassessment and never an approval", () => {
    expect(issuesOf(schema.safeParse(reviewForm({ outcome: "" })))).toContain(
      "outcome:risks.review.errors.outcomeRequired"
    );
    expect(schema.safeParse(reviewForm({ outcome: "SIGNED" })).success).toBe(false);
    for (const outcome of ["CHANGED", "NO_CHANGE"]) {
      expect(schema.safeParse(reviewForm({ outcome })).success).toBe(true);
    }
    for (const outcome of ["APPROVED", "RESIDUAL_ACCEPTED"]) {
      expect(schema.safeParse(reviewForm({ outcome })).success).toBe(false);
    }
  });

  test("requires a note within the server's limit", () => {
    expect(issuesOf(schema.safeParse(reviewForm({ note: "   " })))).toContain(
      "note:risks.review.errors.noteRequired"
    );
    const long = "x".repeat(RISK_REVIEW_NOTE_MAX_LENGTH + 1);
    expect(issuesOf(schema.safeParse(reviewForm({ note: long })))).toContain(
      "note:risks.errors.tooLong"
    );
  });

  test("takes no reviewers, meaning the member recording it, and at most ten", () => {
    expect(schema.safeParse(reviewForm({ reviewerIds: [] })).success).toBe(true);
    const tooMany = Array.from({ length: RISK_REVIEW_REVIEWERS_MAX + 1 }, (_, i) => `u-${i}`);
    expect(issuesOf(schema.safeParse(reviewForm({ reviewerIds: tooMany })))).toContain(
      "reviewerIds:risks.review.errors.tooManyReviewers"
    );
  });

  test("refuses a review day that is missing or after today", () => {
    expect(issuesOf(schema.safeParse(reviewForm({ reviewedOn: "" })))).toContain(
      "reviewedOn:risks.review.errors.reviewedOnRequired"
    );
    expect(
      issuesOf(
        schema.safeParse(reviewForm({ reviewedOn: "2026-12-10", nextReviewOn: "2027-01-10" }))
      )
    ).toEqual(["reviewedOn:risks.review.errors.reviewedOnFuture"]);
  });

  test("the next review lies after the review day and at most 24 months later", () => {
    expect(issuesOf(schema.safeParse(reviewForm({ nextReviewOn: "" })))).toEqual([
      "nextReviewOn:risks.review.errors.nextReviewRequired",
    ]);
    expect(issuesOf(schema.safeParse(reviewForm({ nextReviewOn: TODAY })))).toEqual([
      "nextReviewOn:risks.review.errors.nextReviewNotAfter",
    ]);
    expect(schema.safeParse(reviewForm({ nextReviewOn: "2026-12-10" })).success).toBe(true);
    expect(schema.safeParse(reviewForm({ nextReviewOn: "2028-12-09" })).success).toBe(true);
    expect(issuesOf(schema.safeParse(reviewForm({ nextReviewOn: "2028-12-10" })))).toEqual([
      "nextReviewOn:risks.review.errors.nextReviewTooLate",
    ]);
  });
});

describe("risk review request", () => {
  const request = {
    reviewedOn: TODAY,
    outcome: "NO_CHANGE",
    note: "Treatment plan still fits.",
    reviewerIds: [SEEDED_ID],
    nextReviewOn: "2027-06-09",
    version: 0,
  };

  test("takes member ids, a seeded one included", () => {
    expect(riskReviewCreateRequestSchema.safeParse(request).success).toBe(true);
    expect(
      riskReviewCreateRequestSchema.safeParse({ ...request, reviewerIds: ["not-an-id"] }).success
    ).toBe(false);
  });

  test("refuses an approving outcome, which only the owner gives", () => {
    for (const outcome of ["APPROVED", "RESIDUAL_ACCEPTED"]) {
      expect(riskReviewCreateRequestSchema.safeParse({ ...request, outcome }).success).toBe(false);
    }
  });

  test("refuses a date that is not a calendar day and an empty note", () => {
    expect(
      riskReviewCreateRequestSchema.safeParse({ ...request, nextReviewOn: "2027-06-09T00:00:00Z" })
        .success
    ).toBe(false);
    expect(riskReviewCreateRequestSchema.safeParse({ ...request, note: "" }).success).toBe(false);
  });
});

describe("review state", () => {
  test("a reviewer reads by name, or by id without one", () => {
    expect(reviewerName({ id: USER_ID, firstName: "Ada", lastName: "Lovelace" })).toBe(
      "Ada Lovelace"
    );
    expect(reviewerName({ id: USER_ID, firstName: null, lastName: " " })).toBe(USER_ID);
  });
});

describe("next review proposal", () => {
  const proposed = defaultNextReviewOn(TODAY);

  test("follows a changed review day while the user kept the proposal", () => {
    expect(followedNextReviewOn("2026-11-30", proposed, proposed)).toBe("2027-05-30");
  });

  test("keeps a date the user chose", () => {
    expect(followedNextReviewOn("2026-11-30", "2027-01-15", proposed)).toBeNull();
  });

  test("proposes nothing for a review day that is not a full date", () => {
    expect(followedNextReviewOn("", proposed, proposed)).toBeNull();
    expect(followedNextReviewOn("2026-13-01", proposed, proposed)).toBeNull();
  });

  test("proposes nothing when the proposal is unchanged", () => {
    expect(followedNextReviewOn(TODAY, proposed, proposed)).toBeNull();
  });
});

describe("reviewer options", () => {
  function member(overrides: Partial<OrganizationMemberRow>): OrganizationMemberRow {
    return {
      id: SEEDED_ID,
      userId: USER_ID,
      firstName: "Ada",
      lastName: "Lovelace",
      email: "ada@example.com",
      role: "ADMIN",
      status: "ACTIVE",
      kind: "HUMAN",
      agentRole: null,
      agentFlow: null,
      agentProvider: null,
      positions: [],
      ...overrides,
    };
  }

  test("lists the active members by user id, named or by email", () => {
    const options = reviewerOptions([
      member({}),
      member({ userId: "u-2", firstName: " ", lastName: "", email: "grace@example.com" }),
      member({ userId: "u-3", status: "DISABLED", email: "gone@example.com" }),
    ]);
    expect(options).toEqual([
      { value: USER_ID, label: "Ada Lovelace" },
      { value: "u-2", label: "grace@example.com" },
    ]);
  });

  test("leaves an agent out, since a review or a risk names only a person", () => {
    const options = reviewerOptions([
      member({}),
      member({
        userId: "u-4",
        firstName: "Skills",
        lastName: "Bot",
        email: "skills@example.com",
        kind: "AGENT",
        agentRole: "CYBERSECURITY_ENGINEER",
        agentFlow: "ROUTINE",
        agentProvider: "ANTHROPIC",
      }),
    ]);
    expect(options).toEqual([{ value: USER_ID, label: "Ada Lovelace" }]);
  });

  test("finds the members who hold the internal auditor position", () => {
    const ids = internalAuditorIds([
      member({ positions: ["CISO"] }),
      member({ userId: "u-5", positions: ["CONSULTANT", "INTERNAL_AUDITOR"] }),
    ]);
    expect([...ids]).toEqual(["u-5"]);
  });

  test("the owner picker shows an internal auditor but refuses them, with the reason", () => {
    const options = riskOwnerOptions(
      [
        member({}),
        member({
          userId: "u-5",
          firstName: "Ina",
          lastName: "Audit",
          positions: ["INTERNAL_AUDITOR"],
        }),
      ],
      "internal auditor"
    );
    expect(options).toEqual([
      { value: USER_ID, label: "Ada Lovelace" },
      { value: "u-5", label: "Ina Audit", disabled: true, disabledLabel: "internal auditor" },
    ]);
  });

  test("the owner filter offers every member, a disabled one included", () => {
    const options = ownerFilterOptions([
      member({}),
      member({ userId: "u-3", status: "DISABLED", firstName: "Gone", lastName: "Member" }),
    ]);
    expect(options).toEqual([
      { value: USER_ID, label: "Ada Lovelace" },
      { value: "u-3", label: "Gone Member" },
    ]);
  });
});

describe("an internal auditor stays independent", () => {
  const OWNER_ID = SEEDED_ID;
  const AUDITOR_ID = "7d1f4a0e-6a3b-4c0e-9a55-2f0c1b8d9e11";
  const auditors: ReadonlySet<string> = new Set([AUDITOR_ID]);

  test("the risk form refuses an internal auditor as the owner", () => {
    const form = createRiskFormSchema(t, auditors);
    const values: RiskFormInput = {
      ...riskFormDefaults(),
      title: "Leaked deploy key",
      ownerId: AUDITOR_ID,
      assetIds: ["asset-1"],
    };
    expect(issuesOf(form.safeParse(values))).toEqual(["ownerId:risks.errors.ownerInternalAuditor"]);
    expect(form.safeParse({ ...values, ownerId: OWNER_ID }).success).toBe(true);
  });
});

describe("review refusals on a field", () => {
  test.each([
    ["KAZ_VAL_097", "reviewedOn", "reviewDateInFuture"],
    ["KAZ_VAL_098", "nextReviewOn", "nextReviewOutOfRange"],
    ["KAZ_VAL_099", "reviewerIds", "reviewerNotMember"],
    ["KAZ_VAL_109", "outcome", "reviewOutcomeReserved"],
  ])("%s is marked on %s", (code, field, key) => {
    expect(reviewFieldError(new ApiError("refused", { code }))).toEqual({
      field: field as "reviewedOn",
      key: key as "reviewDateInFuture",
    });
  });

  test("a refusal of no single field marks none", () => {
    expect(reviewFieldError(new ApiError("refused", { code: "KAZ_STA_033" }))).toBeNull();
    expect(reviewFieldError(new Error("boom"))).toBeNull();
  });
});
