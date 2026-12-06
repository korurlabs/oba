import { afterAll, beforeEach, describe, expect, mock, test } from "bun:test";
import { renderToStaticMarkup } from "react-dom/server";
import { NextIntlClientProvider } from "next-intl";
import en from "@/locales/en.json";
import type {
  ComplianceFramework,
  ComplianceRequirement,
  ComplianceRequirementStatus,
} from "../schemas";

// The reader, the framework and the rows are stand-ins; the page, its
// columns, the access rule and the messages are real.
let role: "OWNER" | "ADMIN" | "MEMBER";
const ORGANIZATION_ID = "org-1";

function makeRequirement(
  code: string,
  title: string,
  overrides: Partial<ComplianceRequirement> = {}
): ComplianceRequirement {
  return {
    id: `r-${code}`,
    key: `ISO27001:2022/${code}`,
    frameworkKey: "ISO27001:2022",
    code,
    title,
    description: `What ${code} asks`,
    guidance: `How ${code} looks in practice`,
    theme: "TECHNOLOGICAL",
    sortOrder: 1,
    applicable: true,
    justification: null,
    applicabilityUpdatedAt: null,
    applicabilityUpdatedById: null,
    applicabilityUpdatedByFirstName: null,
    applicabilityUpdatedByLastName: null,
    status: "IMPLEMENTED",
    controls: [],
    ...overrides,
  };
}

function makeFramework(
  readiness: Partial<ComplianceFramework["readiness"]> = {}
): ComplianceFramework {
  return {
    id: "f-1",
    key: "ISO27001:2022",
    name: "ISO/IEC 27001",
    version: "2022",
    publisher: "ISO/IEC",
    description: null,
    readiness: {
      requirementCount: 10,
      applicableCount: 9,
      notApplicableCount: 1,
      implementedCount: 4,
      partiallyImplementedCount: 2,
      notImplementedCount: 3,
      readinessPercentage: 56,
      ...readiness,
    },
  };
}

let requirements: ComplianceRequirement[];
let requirementsState: { isPending: boolean; isError: boolean };
let frameworks: ComplianceFramework[];
let frameworkState: { isPending: boolean; isError: boolean };
let filters: {
  search: string | null;
  applicable: "yes" | "no" | null;
  sortBy: "sortOrder" | "title";
  sortDirection: "asc" | "desc";
};

const actualGetMe = { ...(await import("@oba/shared/features/users/hooks/use-get-me")) };
const actualSoa = { ...(await import("../hooks/use-statement-of-applicability")) };
const actualFilterParams = { ...(await import("../hooks/use-soa-filter-params")) };
const actualNavigation = { ...(await import("@oba/shared/libs/i18n/navigation")) };

mock.module("@oba/shared/features/users/hooks/use-get-me", () => ({
  ...actualGetMe,
  useGetMe: () => ({
    data: {
      data: {
        defaultOrganizationId: ORGANIZATION_ID,
        organizations: [{ id: ORGANIZATION_ID, name: "Org", role }],
      },
    },
  }),
}));
mock.module("../hooks/use-soa-filter-params", () => ({
  ...actualFilterParams,
  useSoaFilterParams: () => [filters, () => Promise.resolve(new URLSearchParams())],
}));
mock.module("../hooks/use-statement-of-applicability", () => ({
  ...actualSoa,
  useFramework: () => ({
    data: frameworkState.isPending || frameworkState.isError ? undefined : { data: frameworks },
    ...frameworkState,
    isFetching: false,
    refetch: () => Promise.resolve(),
  }),
  useRequirements: () => ({
    data:
      requirementsState.isPending || requirementsState.isError ? undefined : { data: requirements },
    ...requirementsState,
    isFetching: false,
    refetch: () => Promise.resolve(),
  }),
  useSetRequirementApplicability: () => ({ isPending: false, mutate: () => undefined }),
}));
mock.module("@oba/shared/libs/i18n/navigation", () => ({
  ...actualNavigation,
  Link: ({ children, href }: { children: React.ReactNode; href: string }) => (
    <a href={href}>{children}</a>
  ),
}));

afterAll(() => {
  mock.module("@oba/shared/features/users/hooks/use-get-me", () => actualGetMe);
  mock.module("../hooks/use-statement-of-applicability", () => actualSoa);
  mock.module("../hooks/use-soa-filter-params", () => actualFilterParams);
  mock.module("@oba/shared/libs/i18n/navigation", () => actualNavigation);
});

const { StatementOfApplicability } = await import("./statement-of-applicability");
const { RequirementStatusChip } = await import("./requirement-status-chip");
const { RequirementTitle } = await import("./requirement-title");

function render(node: React.ReactNode): string {
  return renderToStaticMarkup(
    <NextIntlClientProvider locale="en" messages={en} timeZone="UTC">
      {node}
    </NextIntlClientProvider>
  );
}

const markup = () => render(<StatementOfApplicability />);
const soa = en.compliance.soa;

beforeEach(() => {
  role = "MEMBER";
  requirements = [
    makeRequirement("A.8.13", "Information backup", {
      controls: [{ id: "c-51", key: "KCTL-51", name: "Backups", outcome: "PASS" }],
    }),
    makeRequirement("A.7.1", "Physical security perimeters", {
      theme: "PHYSICAL",
      applicable: false,
      justification: "Fully remote, no offices",
      applicabilityUpdatedAt: "2026-12-06T09:00:00Z",
      applicabilityUpdatedById: "u-1",
      applicabilityUpdatedByFirstName: "Ayla",
      applicabilityUpdatedByLastName: "Demir",
      status: "NOT_APPLICABLE",
    }),
    makeRequirement("X.1", "A requirement without a theme", { theme: null }),
  ];
  requirementsState = { isPending: false, isError: false };
  frameworks = [makeFramework()];
  frameworkState = { isPending: false, isError: false };
  filters = { search: null, applicable: null, sortBy: "sortOrder", sortDirection: "asc" };
});

describe("StatementOfApplicability rows", () => {
  test("shows code, title, theme, applicability, justification, linked controls and status", () => {
    const html = markup();
    expect(html).toContain("A.8.13");
    expect(html).toContain("Information backup");
    expect(html).toContain(soa.themes.TECHNOLOGICAL);
    expect(html).toContain(soa.themes.PHYSICAL);
    expect(html).toContain(soa.applicable.yes);
    expect(html).toContain(soa.applicable.no);
    expect(html).toContain("Fully remote, no offices");
    expect(html).toContain("Set by Ayla Demir");
    expect(html.match(/Set by/g)).toHaveLength(1);
    expect(html).toContain("A requirement without a theme");
    expect(html).toContain('href="/compliance/controls?search=KCTL-51"');
    expect(html).toContain(soa.statuses.IMPLEMENTED);
    expect(html).toContain(soa.noControls);
  });

  test("is titled Requirements with the SoA named in its subtitle", () => {
    const html = markup();
    expect(html).toContain(soa.title);
    expect(soa.title).toBe("Requirements");
    expect(html).toContain(soa.description);
    expect(soa.description).toContain("Statement of Applicability (SoA)");
    expect(html).toContain('href="/compliance"');
  });

  test("a MEMBER reads without edit buttons and sees the read-only note", () => {
    const html = markup();
    expect(html).toContain(soa.readOnly);
    expect(html).not.toContain("Change applicability of");
  });

  test.each(["ADMIN", "OWNER"] as const)("an %s gets an edit button per row", (value) => {
    role = value;
    const html = markup();
    expect(html).not.toContain(soa.readOnly);
    expect(html).toContain("Change applicability of A.8.13");
    expect(html).toContain("Change applicability of A.7.1");
  });
});

describe("StatementOfApplicability readiness", () => {
  test("shows the percentage, the applicable count and the not implemented count", () => {
    const html = markup();
    expect(html).toContain("56%");
    expect(html).toContain("9 of 10 applicable");
    expect(html).toContain("3 not implemented");
  });

  test("shows a dash, not 0 %, when nothing is applicable", () => {
    frameworks = [
      makeFramework({
        applicableCount: 0,
        notApplicableCount: 10,
        implementedCount: 0,
        partiallyImplementedCount: 0,
        notImplementedCount: 0,
        readinessPercentage: 0,
      }),
    ];
    const html = markup();
    expect(html).toContain(">–<");
    expect(html).not.toContain(">0%<");
    expect(html).toContain(soa.readiness.noneApplicable);
  });

  test("a failed framework read shows an error with retry and keeps the table", () => {
    frameworkState = { isPending: false, isError: true };
    const html = markup();
    expect(html).toContain(soa.readiness.loadError);
    expect(html).toContain("Information backup");
  });

  test("a missing framework says so", () => {
    frameworks = [];
    expect(markup()).toContain(soa.readiness.missingTitle);
  });

  test("a loading framework shows a busy tile", () => {
    frameworkState = { isPending: true, isError: false };
    expect(markup()).toContain('aria-busy="true"');
  });
});

describe("StatementOfApplicability states", () => {
  test("no requirement at all shows the empty state", () => {
    requirements = [];
    const html = markup();
    expect(html).toContain(soa.empty);
    expect(html).toContain(soa.emptyDescription);
    expect(html).not.toContain(soa.filter.clear);
  });

  test("no match under a filter offers to clear the filters", () => {
    requirements = [];
    filters = { ...filters, applicable: "no" };
    const html = markup();
    expect(html).toContain(soa.emptyFiltered);
    expect(html).toContain(soa.emptyFilteredDescription);
    expect(html).toContain(soa.filter.clear);
  });

  test("a failed list read shows an error with retry", () => {
    requirementsState = { isPending: false, isError: true };
    const html = markup();
    expect(html).toContain(en.errors.somethingWentWrong);
    expect(html).toContain(en.errors.tryAgain);
  });
});

describe("requirement details", () => {
  test("the table stays compact: rows start closed, without description or guidance", () => {
    const html = markup();
    expect(html).toContain('aria-expanded="false"');
    expect(html).not.toContain('aria-expanded="true"');
    expect(html).not.toContain("What A.8.13 asks");
    expect(html).not.toContain(soa.details.description);
  });

  test("an opened row shows what it asks and how it looks in practice", () => {
    const requirement = makeRequirement("A.8.13", "Information backup");
    const html = render(
      <RequirementTitle requirement={requirement} isExpanded onToggle={() => undefined} />
    );
    expect(html).toContain('aria-expanded="true"');
    expect(html).toContain(soa.details.description);
    expect(html).toContain("What A.8.13 asks");
    expect(html).toContain(soa.details.guidance);
    expect(html).toContain("How A.8.13 looks in practice");
  });

  test("the labels exist in EN, TR and NL", async () => {
    expect(soa.details).toEqual({ description: "What it asks", guidance: "In practice" });
    for (const locale of ["tr", "nl"]) {
      const messages = (await import(`@/locales/${locale}.json`)).default as typeof en;
      expect(messages.compliance.soa.details.description.length).toBeGreaterThan(0);
      expect(messages.compliance.soa.details.guidance.length).toBeGreaterThan(0);
    }
  });
});

describe("RequirementStatusChip", () => {
  test.each(["IMPLEMENTED", "PARTIALLY_IMPLEMENTED", "NOT_IMPLEMENTED", "NOT_APPLICABLE"] as const)(
    "%s shows its own label",
    (status: ComplianceRequirementStatus) => {
      expect(render(<RequirementStatusChip status={status} />)).toContain(soa.statuses[status]);
    }
  );
});
