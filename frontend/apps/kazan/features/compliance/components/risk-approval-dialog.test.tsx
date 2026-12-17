import { afterAll, describe, expect, mock, test } from "bun:test";
import type { ReactNode } from "react";
import { renderToStaticMarkup } from "react-dom/server";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { NextIntlClientProvider } from "next-intl";
import shared from "@oba/shared/locales/en.json";
import { addMonthsToDateOnly, todayDateOnly } from "@oba/shared/lib/date-only";
import en from "@/locales/en.json";
import type { RiskDetailResponse } from "../schemas";

// The dialog's content sits in a portal that a static render leaves out, so the
// dialog shows it in place; the approval hook and the detail read are replaced.
// The form body is real.
const actualDialog = { ...(await import("@/components/ui/dialog")) };
const actualRisks = { ...(await import("../hooks/use-risks")) };
const passthrough = ({ children }: { children?: ReactNode }) => <div>{children}</div>;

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
  useApproveRisk: () => ({ isPending: false, mutate: () => undefined }),
  useRiskDetail: () => ({
    data: detail ? { success: true, message: "ok", data: detail } : undefined,
    isPending: false,
    isError: detail === null,
    isFetching: false,
    refetch: () => undefined,
  }),
}));
afterAll(() => {
  mock.module("@/components/ui/dialog", () => actualDialog);
  mock.module("../hooks/use-risks", () => actualRisks);
});

const { RiskApprovalDialog } = await import("./risk-approval-dialog");

const approve = en.compliance.risks.approve;
const reviewFields = en.compliance.risks.review.fields;

function makeRisk(): RiskDetailResponse {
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
  };
}

// The page shows the risk as makeRisk() builds it, unless a test passes its own copy.
function render(read: RiskDetailResponse | null, shown: RiskDetailResponse = makeRisk()): string {
  detail = read;
  return renderToStaticMarkup(
    <QueryClientProvider client={new QueryClient()}>
      <NextIntlClientProvider locale="en" messages={{ ...shared, ...en }} timeZone="UTC">
        <RiskApprovalDialog risk={shown} open onOpenChange={() => undefined} />
      </NextIntlClientProvider>
    </QueryClientProvider>
  );
}

describe("RiskApprovalDialog", () => {
  test("asks the owner for the next review and an optional note", () => {
    const html = render(makeRisk());
    expect(html).toContain(approve.title.replace("{key}", "KRSK-03"));
    expect(html).toContain(approve.description);
    expect(html).toContain(reviewFields.nextReviewOn);
    expect(html).toContain(approve.nextReviewHint);
    expect(html).toContain(reviewFields.note);
    expect(html).toContain(approve.noteHint);
    expect(html).toContain(approve.submit);
  });

  test("proposes the next review six months after today", () => {
    const html = render(makeRisk());
    expect(html).toContain(`value="${addMonthsToDateOnly(todayDateOnly(), 6)}"`);
  });

  test("a risk changed since the page read it asks the owner to reload instead of approving", () => {
    const changed = { ...makeRisk(), updatedAt: "2026-11-26T09:00:00Z", version: 5 };
    const html = render(changed);
    expect(html).toContain(approve.errors.stale);
    expect(html).toContain(en.compliance.toast.reload);
    expect(html).not.toContain(approve.submit);
    expect(html).not.toContain(reviewFields.nextReviewOn);
  });

  test("a risk whose detail cannot be read shows the error instead of the form", () => {
    const html = render(null);
    expect(html).toContain(en.compliance.register.detailLoadError);
    expect(html).not.toContain(approve.submit);
  });
});
