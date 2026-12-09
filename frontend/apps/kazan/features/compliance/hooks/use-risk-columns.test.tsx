import { describe, expect, test } from "bun:test";
import type { ReactNode } from "react";
import { renderToStaticMarkup } from "react-dom/server";
import { NextIntlClientProvider } from "next-intl";
import type { ColumnDef } from "@tanstack/react-table";
import en from "@/locales/en.json";
import { NO_VALUE } from "../lib/display";
import type { RiskListResponse } from "../schemas";
import { useRiskColumns } from "./use-risk-columns";

const risks = en.compliance.risks;

function makeRisk(overrides: Partial<RiskListResponse> = {}): RiskListResponse {
  return {
    id: "risk-1",
    key: "KRSK-03",
    number: 3,
    title: "Leaked deploy key",
    category: "Access",
    description: null,
    ownerRole: "CISO",
    likelihood: 3,
    impact: 4,
    score: 12,
    level: "HIGH",
    treatment: "REDUCTION",
    treatmentPlan: null,
    residualLevel: "MEDIUM",
    status: "IN_TREATMENT",
    approval: "APPROVED",
    approvedOn: "2026-12-01",
    approvedBy: "CISO and CEO",
    acceptanceJustification: null,
    assets: [{ id: "asset-1", key: "KAST-07", name: "GitHub organization", criticality: "HIGH" }],
    requirements: [],
    controls: [],
    vulnerabilities: [],
    lastReviewedAt: "2026-06-04",
    nextReviewAt: "2099-12-04",
    updatedById: null,
    updatedByFirstName: null,
    updatedByLastName: null,
    createdAt: "2026-11-25T08:30:00Z",
    updatedAt: "2026-11-25T08:30:00Z",
    ...overrides,
  };
}

function wrap(children: ReactNode) {
  return (
    <NextIntlClientProvider locale="en" messages={en} timeZone="UTC">
      {children}
    </NextIntlClientProvider>
  );
}

/** Reads the columns the hook builds. */
function columnsFor(canManage: boolean): ColumnDef<RiskListResponse, unknown>[] {
  let captured: ColumnDef<RiskListResponse, unknown>[] = [];
  function Probe() {
    captured = useRiskColumns({ canManage, onEdit: () => undefined, onDelete: () => undefined });
    return null;
  }
  renderToStaticMarkup(wrap(<Probe />));
  return captured;
}

function cellMarkup(id: string, risk: RiskListResponse, canManage = false): string {
  const column = columnsFor(canManage).find((candidate) => candidate.id === id);
  if (!column || typeof column.cell !== "function") throw new Error(`no cell for ${id}`);
  const render = column.cell as (context: unknown) => ReactNode;
  function Cell() {
    return <>{render({ row: { original: risk } })}</>;
  }
  return renderToStaticMarkup(wrap(<Cell />));
}

const IDS = [
  "key",
  "title",
  "category",
  "assets",
  "ownerRole",
  "likelihood",
  "impact",
  "score",
  "treatment",
  "residualLevel",
  "status",
  "approval",
  "lastReviewedAt",
  "nextReviewAt",
];

describe("useRiskColumns", () => {
  test("a member gets no edit or delete controls; an admin gets the actions column", () => {
    expect(columnsFor(false).map((column) => column.id)).toEqual(IDS);
    expect(columnsFor(true).map((column) => column.id)).toEqual([...IDS, "actions"]);
  });

  test("the admin actions edit and delete the risk by its key", () => {
    const html = cellMarkup("actions", makeRisk(), true);
    expect(html).toContain(`aria-label="${risks.editTitle.replace("{key}", "KRSK-03")}"`);
    expect(html).toContain(`aria-label="${risks.deleteTitle.replace("{key}", "KRSK-03")}"`);
  });

  test("likelihood and impact sort on the server; category, residual and approval do not", () => {
    const byId = new Map(columnsFor(false).map((column) => [column.id, column]));
    expect(byId.get("likelihood")?.enableSorting).not.toBe(false);
    expect(byId.get("impact")?.enableSorting).not.toBe(false);
    for (const id of ["category", "residualLevel", "approval", "lastReviewedAt"]) {
      expect(byId.get(id)?.enableSorting).toBe(false);
    }
  });

  test("the next review sorts on the server", () => {
    const byId = new Map(columnsFor(false).map((column) => [column.id, column]));
    expect(byId.get("nextReviewAt")?.enableSorting).not.toBe(false);
  });

  test("an approval under review shows its label", () => {
    expect(cellMarkup("approval", makeRisk({ approval: "IN_REVIEW" }))).toContain(
      risks.approvals.IN_REVIEW
    );
  });

  test("shows the last and next review days, without the overdue badge while due later", () => {
    const risk = makeRisk();
    expect(cellMarkup("lastReviewedAt", risk)).toContain("Jun 4, 2026");
    const next = cellMarkup("nextReviewAt", risk);
    expect(next).toContain("Dec 4, 2099");
    expect(next).not.toContain(risks.review.overdue);
  });

  test("a risk never reviewed shows the dash and the overdue badge", () => {
    const risk = makeRisk({ lastReviewedAt: null, nextReviewAt: null });
    expect(cellMarkup("lastReviewedAt", risk)).toContain(NO_VALUE);
    const next = cellMarkup("nextReviewAt", risk);
    expect(next).toContain(NO_VALUE);
    expect(next).toContain(risks.review.overdue);
  });

  test("a next review day in the past is overdue", () => {
    const next = cellMarkup("nextReviewAt", makeRisk({ nextReviewAt: "2020-01-01" }));
    expect(next).toContain("Jan 1, 2020");
    expect(next).toContain(risks.review.overdue);
  });

  test("shows category, ratings, residual level and approval", () => {
    const risk = makeRisk();
    expect(cellMarkup("category", risk)).toContain("Access");
    expect(cellMarkup("likelihood", risk)).toContain(">3<");
    expect(cellMarkup("impact", risk)).toContain(">4<");
    expect(cellMarkup("residualLevel", risk)).toContain(en.compliance.risks.levels.MEDIUM);
    expect(cellMarkup("approval", risk)).toContain(risks.approvals.APPROVED);
    expect(cellMarkup("approval", makeRisk({ approval: "DRAFT" }))).toContain(
      risks.approvals.DRAFT
    );
  });

  test("a missing category or residual level shows the dash", () => {
    const risk = makeRisk({ category: null, residualLevel: null });
    expect(cellMarkup("category", risk)).toContain(NO_VALUE);
    expect(cellMarkup("residualLevel", risk)).toContain(NO_VALUE);
  });
});
