import { afterAll, describe, expect, mock, test } from "bun:test";
import type { ReactNode } from "react";
import { renderToStaticMarkup } from "react-dom/server";
import { NextIntlClientProvider } from "next-intl";
import shared from "@oba/shared/locales/en.json";
import en from "@/locales/en.json";
import type { RiskListResponse } from "../../schemas";

// The risk read, the viewer, the router and both dialogs are replaced, so the
// page renders the risk it is given.
const actualRisks = { ...(await import("../../hooks/use-risks")) };
const actualMe = { ...(await import("@oba/shared/features/users/hooks/use-get-me")) };
const actualRiskDialog = { ...(await import("../risk-dialog")) };
const actualReviewDialog = { ...(await import("../risk-review-dialog")) };
const actualNavigation = { ...(await import("@oba/shared/libs/i18n/navigation")) };

function makeRisk(overrides: Partial<RiskListResponse> = {}): RiskListResponse {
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
    approval: "DRAFT",
    approvedOn: null,
    approvedBy: null,
    acceptanceJustification: null,
    assets: [],
    requirements: [],
    controls: [],
    vulnerabilities: [],
    lastReviewedOn: null,
    nextReviewOn: null,
    reviewOverdue: true,
    updatedById: null,
    updatedByFirstName: null,
    updatedByLastName: null,
    createdAt: "2026-11-25T08:30:00Z",
    updatedAt: "2026-11-25T08:30:00Z",
    ...overrides,
  };
}

let risk: RiskListResponse = makeRisk();
const loaded = (data: unknown) => ({
  data: { success: true, message: "ok", data },
  isPending: false,
  isError: false,
  isFetching: false,
  error: null,
  refetch: () => undefined,
});
mock.module("../../hooks/use-risks", () => ({
  ...actualRisks,
  useRiskByKey: () => loaded([risk]),
  useRiskDetail: () => loaded({ ...risk, reviews: [] }),
}));
mock.module("@oba/shared/features/users/hooks/use-get-me", () => ({
  ...actualMe,
  useGetMe: () => ({ data: undefined }),
}));
mock.module("../risk-dialog", () => ({ ...actualRiskDialog, RiskDialog: () => null }));
mock.module("../risk-review-dialog", () => ({
  ...actualReviewDialog,
  RiskReviewDialog: () => null,
}));
mock.module("@oba/shared/libs/i18n/navigation", () => ({
  ...actualNavigation,
  useRouter: () => ({ push: () => undefined, replace: () => undefined }),
  usePathname: () => "/compliance/risks/KRSK-03",
  Link: ({ children, href }: { children: ReactNode; href: string }) => (
    <a href={String(href)}>{children}</a>
  ),
}));
afterAll(() => {
  mock.module("../../hooks/use-risks", () => actualRisks);
  mock.module("@oba/shared/features/users/hooks/use-get-me", () => actualMe);
  mock.module("../risk-dialog", () => actualRiskDialog);
  mock.module("../risk-review-dialog", () => actualReviewDialog);
  mock.module("@oba/shared/libs/i18n/navigation", () => actualNavigation);
});

const { RiskDetailView } = await import("./risk-detail-view");

function render(shown: RiskListResponse): string {
  risk = shown;
  return renderToStaticMarkup(
    <NextIntlClientProvider locale="en" messages={{ ...shared, ...en }} timeZone="UTC">
      <RiskDetailView riskKey="KRSK-03" />
    </NextIntlClientProvider>
  );
}

describe("RiskDetailView ratings", () => {
  const scales = en.compliance.risks.scales;

  test("names the likelihood and impact with the definitions they were rated against", () => {
    const html = render(makeRisk({ likelihood: 2, impact: 5, score: 10, level: "MEDIUM" }));
    expect(html).toContain(`2 ${scales.likelihood["2"].name}`);
    expect(html).toContain(scales.likelihood["2"].definition);
    expect(html).toContain(`5 ${scales.impact["5"].name}`);
    expect(html).toContain(scales.impact["5"].definition);
    expect(html).toContain("2 × 5 = 10");
  });
});

describe("RiskDetailView approval", () => {
  test("names the member who approved", () => {
    const approver = {
      id: "0b6d2f4e-1c3a-4e5b-8f9a-1d2c3b4a5e6f",
      firstName: "Grace",
      lastName: "Hopper",
    };
    const html = render(
      makeRisk({ approval: "APPROVED", approvedOn: "2026-12-01", approvedBy: approver })
    );
    expect(html).toContain("Approved on");
    expect(html).toContain("by Grace Hopper");
    const inReview = render(
      makeRisk({ approval: "IN_REVIEW", approvedOn: "2026-12-01", approvedBy: approver })
    );
    expect(inReview).toContain("In review, last approved on");
    expect(inReview).toContain("by Grace Hopper");
  });
});
