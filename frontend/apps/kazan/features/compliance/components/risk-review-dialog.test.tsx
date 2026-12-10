import { afterAll, describe, expect, mock, test } from "bun:test";
import type { ReactNode } from "react";
import { renderToStaticMarkup } from "react-dom/server";
import { NextIntlClientProvider } from "next-intl";
import shared from "@oba/shared/locales/en.json";
import { addMonthsToDateOnly, todayDateOnly } from "@oba/shared/lib/date-only";
import en from "@/locales/en.json";
import type { RiskDetailResponse, RiskListResponse } from "../schemas";

// The dialog's content sits in a portal that a static render leaves out, so the
// dialog shows it in place; the review hook, the detail read, the member list
// and the current member are replaced. The form body is real.
const actualDialog = { ...(await import("@/components/ui/dialog")) };
const actualRisks = { ...(await import("../hooks/use-risks")) };
const actualMembers = { ...(await import("@/features/users/hooks/use-organization-members")) };
const actualMe = { ...(await import("@oba/shared/features/users/hooks/use-get-me")) };
const passthrough = ({ children }: { children?: ReactNode }) => <div>{children}</div>;
const idleMutation = () => ({ isPending: false, mutate: () => undefined });
const emptyQuery = () => ({
  data: undefined,
  isPending: false,
  isError: false,
  isFetching: false,
  refetch: () => undefined,
});

const ME_ID = "7d1f4a0e-6a3b-4c0e-9a55-2f0c1b8d9e10";

mock.module("@/components/ui/dialog", () => ({
  ...actualDialog,
  Dialog: passthrough,
  DialogContent: passthrough,
  DialogHeader: passthrough,
  DialogFooter: passthrough,
  DialogTitle: ({ children }: { children: ReactNode }) => <h2>{children}</h2>,
  DialogDescription: ({ children }: { children: ReactNode }) => <p>{children}</p>,
}));
// The risk the detail read answers with; null makes the read fail.
let detail: RiskDetailResponse | null = null;
mock.module("../hooks/use-risks", () => ({
  ...actualRisks,
  useReviewRisk: idleMutation,
  useRiskDetail: () => ({
    ...emptyQuery(),
    data: detail ? { success: true, message: "ok", data: detail } : undefined,
    isError: detail === null,
  }),
}));
// The organization's members; a failure shows the picker's error with a retry.
let usersFail = false;
const member = (userId: string, firstName: string, email: string, status = "ACTIVE") => ({
  id: `m-${userId}`,
  userId,
  firstName,
  lastName: firstName ? "Lovelace" : "",
  email,
  role: "ADMIN",
  status,
  positions: [],
});
mock.module("@/features/users/hooks/use-organization-members", () => ({
  ...actualMembers,
  useOrganizationMembers: () => ({
    ...emptyQuery(),
    isError: usersFail,
    data: usersFail
      ? undefined
      : {
          success: true,
          message: "ok",
          data: [
            member(ME_ID, "Ada", "ada@example.com"),
            member("u-2", "", "grace@example.com"),
            member("u-3", "", "gone@example.com", "DISABLED"),
          ],
        },
  }),
}));
mock.module("@oba/shared/features/users/hooks/use-get-me", () => ({
  ...actualMe,
  useGetMe: () => ({ data: { success: true, message: "ok", data: { id: ME_ID } } }),
}));
afterAll(() => {
  mock.module("@/components/ui/dialog", () => actualDialog);
  mock.module("../hooks/use-risks", () => actualRisks);
  mock.module("@/features/users/hooks/use-organization-members", () => actualMembers);
  mock.module("@oba/shared/features/users/hooks/use-get-me", () => actualMe);
});

const { RiskReviewDialog } = await import("./risk-review-dialog");

const review = en.compliance.risks.review;

function makeRisk(overrides: Partial<RiskDetailResponse> = {}): RiskDetailResponse {
  return {
    id: "risk-1",
    key: "KRSK-03",
    number: 3,
    title: "Leaked deploy key",
    category: "Access",
    description: null,
    owner: { id: "0b6d2f4e-1c3a-4e5b-8f9a-1d2c3b4a5e6f", firstName: "Grace", lastName: "Hopper" },
    ownerPositions: ["CISO"],
    likelihood: 3,
    impact: 4,
    score: 12,
    level: "HIGH",
    treatment: "REDUCTION",
    treatmentPlan: null,
    residualLevel: null,
    status: "OPEN",
    approval: "IN_REVIEW",
    approvedOn: null,
    approvedBy: null,
    acceptanceJustification: null,
    assets: [],
    requirements: [],
    controls: [],
    vulnerabilities: [],
    assetIds: [],
    controlIds: [],
    vulnerabilityIds: [],
    lastReviewedOn: null,
    nextReviewOn: null,
    reviewOverdue: true,
    reviews: [],
    updatedById: null,
    updatedByFirstName: null,
    updatedByLastName: null,
    version: 4,
    createdAt: "2026-11-25T08:30:00Z",
    updatedAt: "2026-11-25T08:30:00Z",
    ...overrides,
  };
}

// The shared select reads its empty-list text from the shared messages.
const messages = { ...shared, ...en };

function render(risk: RiskListResponse, read: RiskDetailResponse | null): string {
  detail = read;
  return renderToStaticMarkup(
    <NextIntlClientProvider locale="en" messages={messages} timeZone="UTC">
      <RiskReviewDialog risk={risk} open onOpenChange={() => undefined} />
    </NextIntlClientProvider>
  );
}

describe("RiskReviewDialog", () => {
  test("asks for the review day, outcome, reviewers, note and next review", () => {
    const html = render(makeRisk(), makeRisk());
    expect(html).toContain(review.title.replace("{key}", "KRSK-03"));
    for (const label of [
      review.fields.reviewedOn,
      review.fields.outcome,
      review.fields.reviewers,
      review.fields.note,
      review.fields.nextReviewOn,
    ]) {
      expect(html).toContain(label);
    }
    expect(html).toContain(review.submit);
  });

  test("starts on the viewer's today with the next review six months later", () => {
    const today = todayDateOnly();
    const html = render(makeRisk(), makeRisk());
    expect(html).toContain(`value="${today}"`);
    expect(html).toContain(`value="${addMonthsToDateOnly(today, 6)}"`);
  });

  test("names the current member as reviewer", () => {
    const html = render(makeRisk(), makeRisk());
    expect(html).toContain("Ada Lovelace");
    expect(html).not.toContain("grace@example.com");
  });

  test("a failed member list shows the picker error instead of an empty picker", () => {
    usersFail = true;
    try {
      expect(render(makeRisk(), makeRisk())).toContain(en.compliance.register.pickerError);
    } finally {
      usersFail = false;
    }
  });

  test("a risk whose detail cannot be read shows the error instead of the form", () => {
    const html = render(makeRisk(), null);
    expect(html).toContain(en.compliance.register.detailLoadError);
    expect(html).not.toContain(review.fields.note);
  });
});
