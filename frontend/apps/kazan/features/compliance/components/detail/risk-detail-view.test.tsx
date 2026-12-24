import { afterAll, describe, expect, mock, test } from "bun:test";
import type { ReactNode } from "react";
import { renderToStaticMarkup } from "react-dom/server";
import { NextIntlClientProvider } from "next-intl";
import shared from "@oba/shared/locales/en.json";
import en from "@/locales/en.json";
import type { RiskListResponse } from "../../schemas";

// The risk read, the viewer, the router, the text editor and the dialogs are
// replaced, so the page renders the risk it is given to the member signed in.
const actualRisks = { ...(await import("../../hooks/use-risks")) };
const actualMe = { ...(await import("@oba/shared/features/users/hooks/use-get-me")) };
const actualRiskDialog = { ...(await import("../risk-dialog")) };
const actualReviewDialog = { ...(await import("../risk-review-dialog")) };
const actualApprovalDialog = { ...(await import("../risk-approval-dialog")) };
const actualNavigation = { ...(await import("@oba/shared/libs/i18n/navigation")) };
const actualEditor = { ...(await import("@oba/shared/components/markdown-editor-lazy")) };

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
const OWNER_ID = "0b6d2f4e-1c3a-4e5b-8f9a-1d2c3b4a5e6f";
// The signed-in member's id; undefined while the member is unknown.
let meId: string | undefined;
mock.module("@oba/shared/features/users/hooks/use-get-me", () => ({
  ...actualMe,
  useGetMe: () => ({
    data: meId ? { success: true, message: "ok", data: { id: meId } } : undefined,
  }),
}));
mock.module("../risk-dialog", () => ({ ...actualRiskDialog, RiskDialog: () => null }));
mock.module("../risk-review-dialog", () => ({
  ...actualReviewDialog,
  RiskReviewDialog: () => null,
}));
mock.module("../risk-approval-dialog", () => ({
  ...actualApprovalDialog,
  RiskApprovalDialog: () => null,
}));
mock.module("@oba/shared/libs/i18n/navigation", () => ({
  ...actualNavigation,
  useRouter: () => ({ push: () => undefined, replace: () => undefined }),
  usePathname: () => "/compliance/risks/KRSK-03",
  Link: ({ children, href }: { children: ReactNode; href: string }) => (
    <a href={String(href)}>{children}</a>
  ),
}));
mock.module("@oba/shared/components/markdown-editor-lazy", () => ({
  ...actualEditor,
  MarkdownEditor: ({ mentions }: { mentions?: boolean }) => (
    <div data-editor-mentions={String(mentions ?? false)} />
  ),
}));
afterAll(() => {
  mock.module("../../hooks/use-risks", () => actualRisks);
  mock.module("@oba/shared/features/users/hooks/use-get-me", () => actualMe);
  mock.module("../risk-dialog", () => actualRiskDialog);
  mock.module("../risk-review-dialog", () => actualReviewDialog);
  mock.module("../risk-approval-dialog", () => actualApprovalDialog);
  mock.module("@oba/shared/libs/i18n/navigation", () => actualNavigation);
  mock.module("@oba/shared/components/markdown-editor-lazy", () => actualEditor);
});

const { RiskDetailView } = await import("./risk-detail-view");

function render(shown: RiskListResponse, viewerId?: string): string {
  risk = shown;
  meId = viewerId;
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

describe("RiskDetailView description", () => {
  /** Whether mentions are on, for each Markdown editor on the page. */
  function editorMentions(html: string): string[] {
    return [...html.matchAll(/data-editor-mentions="([^"]+)"/g)].map((match) => match[1]!);
  }

  // A risk's mentions are not stored, so a chip here would link to an item
  // that never lists the risk.
  test("the description shows without mentions", () => {
    const html = render(makeRisk({ description: "The key was in a public log." }));
    expect(editorMentions(html)).toEqual(["false"]);
  });
});

describe("RiskDetailView owner approval", () => {
  // The button ends with its label; the approval state "Approved" never does.
  const approveButton = `${en.compliance.risks.approve.open}</button>`;

  test("the owner may approve a draft and a risk back in review", () => {
    expect(render(makeRisk(), OWNER_ID)).toContain(approveButton);
    expect(render(makeRisk({ approval: "IN_REVIEW" }), OWNER_ID)).toContain(approveButton);
  });

  test("an approved risk offers no approval, even to its owner", () => {
    expect(render(makeRisk({ approval: "APPROVED" }), OWNER_ID)).not.toContain(approveButton);
  });

  test("a member who does not own the risk, or an unknown viewer, cannot approve it", () => {
    expect(render(makeRisk(), "7d1f4a0e-6a3b-4c0e-9a55-2f0c1b8d9e10")).not.toContain(approveButton);
    expect(render(makeRisk())).not.toContain(approveButton);
  });

  test("names the member who approved", () => {
    const approver = { id: OWNER_ID, firstName: "Grace", lastName: "Hopper" };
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
