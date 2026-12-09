import { describe, expect, test } from "bun:test";
import { ApiError } from "@oba/shared/api/axios";
import type { OrganizationMember } from "@oba/shared/features/organizations/schemas";
import { riskFormDefaults, riskFormToRequest } from "../lib/register-forms";
import {
  defaultNextReviewAt,
  followedNextReviewAt,
  isReviewOverdue,
  reviewFieldError,
  reviewerName,
  reviewerOptions,
  riskReviewFormDefaults,
  riskReviewFormToRequest,
} from "../lib/risk-review";
import {
  RISK_APPROVALS,
  RISK_REVIEW_NOTE_MAX_LENGTH,
  RISK_REVIEW_REVIEWERS_MAX,
  RISK_SORT_BY,
  createRiskFormSchema,
  createRiskReviewFormSchema,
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
    expect(RISK_SORT_BY).toContain("nextReviewAt");
    const params = { reviewOverdue: true, sortBy: "nextReviewAt", sortDirection: "asc" };
    expect(riskListParamsSchema.safeParse(params).success).toBe(true);
  });
});

describe("risk form under review", () => {
  const schema = createRiskFormSchema(t, TODAY);
  const form = (overrides: Partial<RiskFormInput>): RiskFormInput => ({
    ...riskFormDefaults(),
    assetIds: ["asset-1"],
    title: "Leaked deploy key",
    approval: "IN_REVIEW",
    ...overrides,
  });

  test("takes the last approval's date and approvers, or neither", () => {
    expect(schema.safeParse(form({})).success).toBe(true);
    expect(
      schema.safeParse(form({ approvedOn: "2026-06-01", approvedBy: "CISO and CEO" })).success
    ).toBe(true);
  });

  test("refuses only one of the two, and a date in the future", () => {
    expect(issuesOf(schema.safeParse(form({ approvedOn: "2026-06-01" })))).toEqual([
      "approvedBy:risks.errors.approvalPairIncomplete",
    ]);
    expect(issuesOf(schema.safeParse(form({ approvedBy: "CISO" })))).toEqual([
      "approvedOn:risks.errors.approvalPairIncomplete",
    ]);
    expect(
      issuesOf(schema.safeParse(form({ approvedOn: "2026-12-10", approvedBy: "CISO" })))
    ).toEqual(["approvedOn:risks.errors.approvedOnFuture"]);
  });

  test("sends the last approval with the risk, which a draft never does", () => {
    const values = schema.parse(form({ approvedOn: "2026-06-01", approvedBy: "CISO" }));
    const request = riskFormToRequest(values);
    expect(request.approval).toBe("IN_REVIEW");
    expect(request.approvedOn).toBe("2026-06-01");
    expect(request.approvedBy).toBe("CISO");
    const draft = riskFormToRequest({ ...values, approval: "DRAFT" });
    expect(draft.approvedOn).toBeNull();
    expect(draft.approvedBy).toBeNull();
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
      nextReviewAt: "2027-06-09",
    });
    expect(riskReviewFormDefaults(undefined, TODAY).reviewerIds).toEqual([]);
    expect(defaultNextReviewAt("2026-08-31")).toBe("2027-02-28");
  });

  test("accepts a complete review and builds its request on the risk's version", () => {
    const values = schema.parse(reviewForm({ note: "  Approved by the CISO.  " }));
    const request = riskReviewFormToRequest(values, 7);
    expect(request).toEqual({
      reviewedOn: TODAY,
      outcome: "NO_CHANGE",
      note: "Approved by the CISO.",
      reviewerIds: [USER_ID],
      nextReviewAt: "2027-06-09",
      version: 7,
    });
    expect(riskReviewCreateRequestSchema.safeParse(request).success).toBe(true);
  });

  test("requires an outcome, chosen from the four", () => {
    expect(issuesOf(schema.safeParse(reviewForm({ outcome: "" })))).toContain(
      "outcome:risks.review.errors.outcomeRequired"
    );
    expect(schema.safeParse(reviewForm({ outcome: "SIGNED" })).success).toBe(false);
    for (const outcome of ["APPROVED", "RESIDUAL_ACCEPTED", "CHANGED", "NO_CHANGE"]) {
      expect(schema.safeParse(reviewForm({ outcome })).success).toBe(true);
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

  test("refuses a review day that is missing or after today on the UTC calendar", () => {
    expect(issuesOf(schema.safeParse(reviewForm({ reviewedOn: "" })))).toContain(
      "reviewedOn:risks.review.errors.reviewedOnRequired"
    );
    expect(
      issuesOf(
        schema.safeParse(reviewForm({ reviewedOn: "2026-12-10", nextReviewAt: "2027-01-10" }))
      )
    ).toEqual(["reviewedOn:risks.review.errors.reviewedOnFuture"]);
  });

  test("the next review lies after the review day and at most 24 months later", () => {
    expect(issuesOf(schema.safeParse(reviewForm({ nextReviewAt: "" })))).toEqual([
      "nextReviewAt:risks.review.errors.nextReviewRequired",
    ]);
    expect(issuesOf(schema.safeParse(reviewForm({ nextReviewAt: TODAY })))).toEqual([
      "nextReviewAt:risks.review.errors.nextReviewNotAfter",
    ]);
    expect(schema.safeParse(reviewForm({ nextReviewAt: "2026-12-10" })).success).toBe(true);
    expect(schema.safeParse(reviewForm({ nextReviewAt: "2028-12-09" })).success).toBe(true);
    expect(issuesOf(schema.safeParse(reviewForm({ nextReviewAt: "2028-12-10" })))).toEqual([
      "nextReviewAt:risks.review.errors.nextReviewTooLate",
    ]);
  });
});

describe("risk review request", () => {
  const request = {
    reviewedOn: TODAY,
    outcome: "APPROVED",
    note: "Treatment plan approved.",
    reviewerIds: [SEEDED_ID],
    nextReviewAt: "2027-06-09",
    version: 0,
  };

  test("takes member ids, a seeded one included", () => {
    expect(riskReviewCreateRequestSchema.safeParse(request).success).toBe(true);
    expect(
      riskReviewCreateRequestSchema.safeParse({ ...request, reviewerIds: ["not-an-id"] }).success
    ).toBe(false);
  });

  test("refuses a date that is not a calendar day and an empty note", () => {
    expect(
      riskReviewCreateRequestSchema.safeParse({ ...request, nextReviewAt: "2027-06-09T00:00:00Z" })
        .success
    ).toBe(false);
    expect(riskReviewCreateRequestSchema.safeParse({ ...request, note: "" }).success).toBe(false);
  });
});

describe("review state", () => {
  test("a review is overdue when never planned or planned before today (UTC)", () => {
    expect(isReviewOverdue(null, TODAY)).toBe(true);
    expect(isReviewOverdue("2026-12-08", TODAY)).toBe(true);
    expect(isReviewOverdue(TODAY, TODAY)).toBe(false);
    expect(isReviewOverdue("2027-06-09", TODAY)).toBe(false);
  });

  test("a reviewer reads by name, or by id without one", () => {
    expect(reviewerName({ id: USER_ID, firstName: "Ada", lastName: "Lovelace" })).toBe(
      "Ada Lovelace"
    );
    expect(reviewerName({ id: USER_ID, firstName: null, lastName: " " })).toBe(USER_ID);
  });
});

describe("next review proposal", () => {
  const proposed = defaultNextReviewAt(TODAY);

  test("follows a changed review day while the user kept the proposal", () => {
    expect(followedNextReviewAt("2026-11-30", proposed, proposed)).toBe("2027-05-30");
  });

  test("keeps a date the user chose", () => {
    expect(followedNextReviewAt("2026-11-30", "2027-01-15", proposed)).toBeNull();
  });

  test("proposes nothing for a review day that is not a full date", () => {
    expect(followedNextReviewAt("", proposed, proposed)).toBeNull();
    expect(followedNextReviewAt("2026-13-01", proposed, proposed)).toBeNull();
  });

  test("proposes nothing when the proposal is unchanged", () => {
    expect(followedNextReviewAt(TODAY, proposed, proposed)).toBeNull();
  });
});

describe("reviewer options", () => {
  function member(overrides: Partial<OrganizationMember>): OrganizationMember {
    return {
      id: SEEDED_ID,
      userId: USER_ID,
      firstName: "Ada",
      lastName: "Lovelace",
      email: "ada@example.com",
      role: "ADMIN",
      status: "ACTIVE",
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
});

describe("review refusals on a field", () => {
  test.each([
    ["KAZ_VAL_097", "reviewedOn", "reviewDateInFuture"],
    ["KAZ_VAL_098", "nextReviewAt", "nextReviewOutOfRange"],
    ["KAZ_VAL_099", "reviewerIds", "reviewerNotMember"],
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
