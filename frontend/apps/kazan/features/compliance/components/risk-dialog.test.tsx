import { afterAll, describe, expect, mock, test } from "bun:test";
import type { ReactNode } from "react";
import { renderToStaticMarkup } from "react-dom/server";
import { NextIntlClientProvider } from "next-intl";
import shared from "@oba/shared/locales/en.json";
import en from "@/locales/en.json";
import type { RiskDetailResponse } from "../schemas";

// The dialog's content sits in a portal that a static render leaves out, so the
// dialog shows it in place; the save hooks, the detail read and the picker
// queries are replaced. The form body is real.
const actualDialog = { ...(await import("@/components/ui/dialog")) };
const actualRisks = { ...(await import("../hooks/use-risks")) };
const actualAssetPicker = { ...(await import("../hooks/use-asset-picker")) };
const actualSoa = { ...(await import("../hooks/use-statement-of-applicability")) };
const actualVulnerabilities = {
  ...(await import("@/features/vulnerabilities/hooks/use-vulnerabilities")),
};
const passthrough = ({ children }: { children?: ReactNode }) => <div>{children}</div>;
const idleMutation = () => ({ isPending: false, mutate: () => undefined });
const emptyQuery = () => ({
  data: undefined,
  isPending: false,
  isError: false,
  isFetching: false,
  refetch: () => undefined,
});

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
const detailQuery = () => ({
  ...emptyQuery(),
  data: detail ? { success: true, message: "ok", data: detail } : undefined,
  isError: detail === null,
});

mock.module("../hooks/use-risks", () => ({
  ...actualRisks,
  useCreateRisk: idleMutation,
  useUpdateRisk: idleMutation,
  useRiskDetail: detailQuery,
}));
const emptyPicker = () => ({
  options: [],
  onSearchChange: () => undefined,
  isLoading: false,
  query: emptyQuery(),
});
mock.module("../hooks/use-asset-picker", () => ({
  ...actualAssetPicker,
  useAssetPicker: emptyPicker,
}));
mock.module("../hooks/use-statement-of-applicability", () => ({
  ...actualSoa,
  useRequirements: emptyQuery,
}));
mock.module("@/features/vulnerabilities/hooks/use-vulnerabilities", () => ({
  ...actualVulnerabilities,
  useVulnerabilities: emptyQuery,
}));
afterAll(() => {
  mock.module("@/components/ui/dialog", () => actualDialog);
  mock.module("../hooks/use-risks", () => actualRisks);
  mock.module("../hooks/use-asset-picker", () => actualAssetPicker);
  mock.module("../hooks/use-statement-of-applicability", () => actualSoa);
  mock.module("@/features/vulnerabilities/hooks/use-vulnerabilities", () => actualVulnerabilities);
});

const { RiskDialog } = await import("./risk-dialog");

const fields = en.compliance.risks.fields;

function makeRisk(overrides: Partial<RiskDetailResponse> = {}): RiskDetailResponse {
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
    residualLevel: null,
    status: "OPEN",
    approval: "DRAFT",
    approvedOn: null,
    approvedBy: null,
    acceptanceJustification: null,
    assets: [{ id: "asset-1", key: "KAST-07", name: "GitHub organization", criticality: "HIGH" }],
    requirements: [],
    controls: [],
    vulnerabilities: [],
    assetIds: ["asset-1"],
    requirementIds: [],
    vulnerabilityIds: [],
    updatedById: null,
    updatedByFirstName: null,
    updatedByLastName: null,
    version: 0,
    createdAt: "2026-11-25T08:30:00Z",
    updatedAt: "2026-11-25T08:30:00Z",
    ...overrides,
  };
}

// The shared select reads its empty-list text from the shared messages.
const messages = { ...shared, ...en };

function render(risk?: RiskDetailResponse): string {
  detail = risk ?? null;
  return renderToStaticMarkup(
    <NextIntlClientProvider locale="en" messages={messages} timeZone="UTC">
      <RiskDialog risk={risk} open onOpenChange={() => undefined} />
    </NextIntlClientProvider>
  );
}

describe("RiskDialog detail read", () => {
  test("an edit whose detail cannot be read shows the error instead of the form", () => {
    detail = null;
    const html = renderToStaticMarkup(
      <NextIntlClientProvider locale="en" messages={messages} timeZone="UTC">
        <RiskDialog risk={makeRisk()} open onOpenChange={() => undefined} />
      </NextIntlClientProvider>
    );
    expect(html).toContain(en.compliance.register.detailLoadError);
    expect(html).not.toContain(fields.approval);
  });
});

describe("RiskDialog approval fields", () => {
  test("a draft risk shows no approval date or approvers", () => {
    const html = render(makeRisk());
    expect(html).toContain(fields.approval);
    expect(html).not.toContain(fields.approvedOn);
    expect(html).not.toContain(fields.approvedByHint);
  });

  test("a new risk starts as a draft without them", () => {
    const html = render();
    expect(html).not.toContain(fields.approvedOn);
    expect(html).not.toContain(fields.approvedByHint);
  });

  test("an approved risk shows the approval date and approvers with their values", () => {
    const html = render(
      makeRisk({ approval: "APPROVED", approvedOn: "2026-12-01", approvedBy: "CISO and CEO" })
    );
    expect(html).toContain(fields.approvedOn);
    expect(html).toContain(fields.approvedByHint);
    expect(html).toContain("2026-12-01");
    expect(html).toContain("CISO and CEO");
  });
});

describe("RiskDialog acceptance justification", () => {
  test("only a risk treated by acceptance asks for a justification", () => {
    expect(render(makeRisk())).not.toContain(fields.acceptanceJustification);
    const accepted = render(
      makeRisk({ treatment: "ACCEPTANCE", acceptanceJustification: "Low impact, costly fix" })
    );
    expect(accepted).toContain(fields.acceptanceJustification);
    expect(accepted).toContain(fields.acceptanceHint);
    expect(accepted).toContain("Low impact, costly fix");
  });
});

describe("RiskDialog derived controls", () => {
  test("each derived control links to the control list by its exact key", () => {
    const html = render(
      makeRisk({
        controls: [
          { id: "c-1", key: "KCTL-1", name: "Backups", outcome: "PASS" },
          { id: "c-2", key: "KCTL-12", name: "Key rotation", outcome: "TODO" },
        ],
      })
    );
    expect(html).toContain(fields.derivedControls);
    expect(html).toContain('href="/compliance/controls?key=KCTL-1"');
    expect(html).toContain('href="/compliance/controls?key=KCTL-12"');
    expect(html).toContain('title="Key rotation"');
  });

  test("a risk without derived controls shows no such section", () => {
    expect(render(makeRisk())).not.toContain(fields.derivedControls);
  });
});
