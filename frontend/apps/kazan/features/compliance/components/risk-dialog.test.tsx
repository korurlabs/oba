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
const actualControls = { ...(await import("../hooks/use-controls")) };
const actualMembers = { ...(await import("@/features/users/hooks/use-organization-members")) };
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
// The organization's controls the picker offers; none here, so a linked
// control's label can only come from the risk itself.
const controlsQuery = () => ({
  ...emptyQuery(),
  data: { success: true, message: "ok", data: [] },
});
mock.module("../hooks/use-controls", () => ({
  ...actualControls,
  useControls: controlsQuery,
}));
mock.module("@/features/vulnerabilities/hooks/use-vulnerabilities", () => ({
  ...actualVulnerabilities,
  useVulnerabilities: emptyQuery,
}));
// The organization's members the owner picker offers; a failure shows the picker's error.
let membersFail = false;
mock.module("@/features/users/hooks/use-organization-members", () => ({
  ...actualMembers,
  useOrganizationMembers: () => ({
    ...emptyQuery(),
    isError: membersFail,
    data: membersFail ? undefined : { success: true, message: "ok", data: [] },
  }),
}));
afterAll(() => {
  mock.module("@/components/ui/dialog", () => actualDialog);
  mock.module("../hooks/use-risks", () => actualRisks);
  mock.module("../hooks/use-asset-picker", () => actualAssetPicker);
  mock.module("../hooks/use-controls", () => actualControls);
  mock.module("@/features/users/hooks/use-organization-members", () => actualMembers);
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
    assets: [{ id: "asset-1", key: "KAST-07", name: "GitHub organization", criticality: "HIGH" }],
    requirements: [],
    controls: [],
    vulnerabilities: [],
    assetIds: ["asset-1"],
    controlIds: [],
    vulnerabilityIds: [],
    lastReviewedOn: null,
    nextReviewOn: null,
    reviewOverdue: true,
    reviews: [],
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
    expect(requiredMarkBefore(html, fields.approvedOn)).toBe(true);
  });
});

/** True when the field labelled `label` carries the required mark. */
function requiredMarkBefore(html: string, label: string): boolean {
  const labelAt = html.indexOf(label);
  return html.slice(labelAt, html.indexOf("<input", labelAt)).includes("text-destructive");
}

describe("RiskDialog approval fields in review", () => {
  test("a risk in review shows the last approval, without requiring it", () => {
    const html = render(
      makeRisk({ approval: "IN_REVIEW", approvedOn: "2026-12-01", approvedBy: "CISO and CEO" })
    );
    expect(html).toContain(fields.approvedOn);
    expect(html).toContain(fields.approvedByHint);
    expect(html).toContain("2026-12-01");
    expect(html).toContain("CISO and CEO");
    expect(requiredMarkBefore(html, fields.approvedOn)).toBe(false);
  });

  test("a risk in review without an approval shows both fields empty", () => {
    const html = render(makeRisk({ approval: "IN_REVIEW" }));
    expect(html).toContain(fields.approvedOn);
    expect(html).toContain(fields.approvedByHint);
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

describe("RiskDialog control picker", () => {
  test("a new risk picks controls, not requirements", () => {
    const html = render();
    expect(html).toContain(fields.controls);
    expect(html).toContain(fields.controlsHint);
    expect(html).not.toContain("ISO 27001 requirements");
  });

  test("a linked control keeps its label while the picker has not loaded it", () => {
    const html = render(
      makeRisk({
        controls: [{ id: "c-1", key: "KCTL-01", name: "Backups", outcome: "PASS" }],
        controlIds: ["c-1"],
      })
    );
    expect(html).toContain("KCTL-01 · Backups");
  });
});

describe("RiskDialog derived requirements", () => {
  test("shows the requirements the saved controls meet, read-only", () => {
    const html = render(
      makeRisk({
        controls: [{ id: "c-1", key: "KCTL-01", name: "Backups", outcome: "PASS" }],
        controlIds: ["c-1"],
        requirements: [
          { id: "q-1", key: "ISO27001", code: "A.8.13", title: "Information backup" },
          { id: "q-2", key: "ISO27001", code: "A.8.14", title: "Redundancy" },
        ],
      })
    );
    expect(html).toContain(fields.derivedRequirements);
    expect(html).toContain("A.8.13");
    expect(html).toContain("Information backup");
    expect(html).toContain("A.8.14");
  });

  test("a risk without derived requirements shows no such section", () => {
    expect(render(makeRisk())).not.toContain(fields.derivedRequirements);
  });
});

describe("RiskDialog owner", () => {
  test("a new risk picks its owner from the members, required", () => {
    const html = render();
    expect(html).toContain(fields.owner);
    expect(html).toContain(fields.ownerHint);
    expect(html).not.toContain("ownerRole");
  });

  test("an edit shows the saved owner by name while the members have not loaded", () => {
    expect(render(makeRisk())).toContain("Grace Hopper");
  });

  test("members that cannot be loaded show the picker's error with a retry", () => {
    membersFail = true;
    try {
      expect(render()).toContain(en.compliance.register.pickerError);
    } finally {
      membersFail = false;
    }
  });
});

describe("RiskDialog rating scales", () => {
  const scales = en.compliance.risks.scales;

  test("shows the definition of the chosen likelihood and impact under their fields", () => {
    const html = render(makeRisk({ likelihood: 2, impact: 5 }));
    expect(html).toContain(scales.likelihood["2"].definition);
    expect(html).toContain(scales.impact["5"].definition);
    expect(html).toContain(fields.impactRule);
    expect(html).not.toContain(scales.likelihood["3"].definition);
  });

  test("a new risk starts at 3 and shows that rating's definitions", () => {
    const html = render();
    expect(html).toContain(scales.likelihood["3"].definition);
    expect(html).toContain(scales.impact["3"].definition);
  });

  test("names the chosen ratings in the pickers", () => {
    const html = render(makeRisk({ likelihood: 4, impact: 1 }));
    expect(html).toContain(`4 ${scales.likelihood["4"].name}`);
    expect(html).toContain(`1 ${scales.impact["1"].name}`);
  });
});
