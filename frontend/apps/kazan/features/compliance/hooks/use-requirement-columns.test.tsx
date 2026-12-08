import { afterAll, describe, expect, mock, test } from "bun:test";
import type { ReactNode } from "react";
import { renderToStaticMarkup } from "react-dom/server";
import { NextIntlClientProvider } from "next-intl";
import type { CellContext, ColumnDef } from "@tanstack/react-table";
import en from "@/locales/en.json";
import type { RequirementListResponse } from "../schemas";

const actualNavigation = { ...(await import("@oba/shared/libs/i18n/navigation")) };

mock.module("@oba/shared/libs/i18n/navigation", () => ({
  ...actualNavigation,
  Link: ({ children, href }: { children: ReactNode; href: string }) => (
    <a href={href}>{children}</a>
  ),
}));

afterAll(() => {
  mock.module("@oba/shared/libs/i18n/navigation", () => actualNavigation);
});

const { useRequirementColumns } = await import("./use-requirement-columns");

function makeRequirement(
  overrides: Partial<RequirementListResponse> = {}
): RequirementListResponse {
  return {
    id: "r-1",
    key: "ISO27001:2022/A.8.13",
    frameworkKey: "ISO27001:2022",
    code: "A.8.13",
    title: "Information backup",
    description: "Keep copies you can restore.",
    guidance: "Daily immutable backups.",
    theme: "TECHNOLOGICAL",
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

function wrap(children: ReactNode) {
  return (
    <NextIntlClientProvider locale="en" messages={en} timeZone="UTC">
      {children}
    </NextIntlClientProvider>
  );
}

/** Reads the columns the hook builds. */
function columnsFor(canManage: boolean): ColumnDef<RequirementListResponse, unknown>[] {
  let captured: ColumnDef<RequirementListResponse, unknown>[] = [];
  function Probe() {
    captured = useRequirementColumns({
      canManage,
      onEditApplicability: () => undefined,
      expandedIds: new Set(),
      onToggleExpanded: () => undefined,
    });
    return null;
  }
  renderToStaticMarkup(wrap(<Probe />));
  return captured;
}

function cellMarkup(id: string, requirement: RequirementListResponse, canManage = false): string {
  const column = columnsFor(canManage).find((candidate) => candidate.id === id);
  if (!column || typeof column.cell !== "function") throw new Error(`no cell for ${id}`);
  const context = {
    row: { original: requirement },
  } as unknown as CellContext<RequirementListResponse, unknown>;
  return renderToStaticMarkup(wrap(<>{column.cell(context)}</>));
}

const soa = en.compliance.soa;

describe("useRequirementColumns", () => {
  test("the sortable column ids are the server's sortBy values; the rest do not sort", () => {
    const columns = columnsFor(false);
    expect(columns.map((column) => column.id)).toEqual([
      "code",
      "title",
      "theme",
      "applicable",
      "controls",
      "status",
    ]);
    const unsortable = columns
      .filter((column) => column.enableSorting === false)
      .map((column) => column.id);
    expect(unsortable).toEqual(["theme", "applicable", "controls", "status"]);
  });

  test("only an admin gets the actions column", () => {
    expect(columnsFor(true).map((column) => column.id)).toContain("actions");
    expect(cellMarkup("actions", makeRequirement(), true)).toContain(
      "Change applicability of A.8.13"
    );
  });

  test("a theme shows its label, a missing theme a dash", () => {
    expect(cellMarkup("theme", makeRequirement())).toContain(soa.themes.TECHNOLOGICAL);
    expect(cellMarkup("theme", makeRequirement({ theme: null }))).toContain(">–<");
  });

  test("the applicable cell shows the justification and who set it", () => {
    const html = cellMarkup(
      "applicable",
      makeRequirement({
        applicable: false,
        justification: "No offices",
        applicabilityUpdatedByFirstName: "Ayla",
        applicabilityUpdatedByLastName: "Demir",
      })
    );
    expect(html).toContain(soa.applicable.no);
    expect(html).toContain("No offices");
    expect(html).toContain("Set by Ayla Demir");
    expect(cellMarkup("applicable", makeRequirement())).not.toContain("Set by");
  });

  test("the justification carries the label of its choice: exclusion or inclusion", () => {
    const excluded = cellMarkup(
      "applicable",
      makeRequirement({ applicable: false, justification: "No offices" })
    );
    expect(excluded).toContain(`${soa.exclusionReason}:`);
    expect(excluded).not.toContain(soa.inclusionReason);

    const included = cellMarkup(
      "applicable",
      makeRequirement({ applicable: true, justification: "Customer contracts require it" })
    );
    expect(included).toContain(`${soa.inclusionReason}:`);
    expect(included).toContain("Customer contracts require it");

    const withoutReason = cellMarkup("applicable", makeRequirement());
    expect(withoutReason).not.toContain(soa.inclusionReason);
    expect(withoutReason).not.toContain(soa.exclusionReason);
  });

  test("linked controls open the control list searched by key; none says so", () => {
    const html = cellMarkup(
      "controls",
      makeRequirement({
        controls: [{ id: "c-51", key: "KCTL-51", name: "Backups", outcome: "PASS" }],
      })
    );
    expect(html).toContain('href="/compliance/controls?key=KCTL-51"');
    expect(cellMarkup("controls", makeRequirement())).toContain(soa.noControls);
  });

  test("the status cell shows the status label", () => {
    expect(cellMarkup("status", makeRequirement({ status: "NOT_IMPLEMENTED" }))).toContain(
      soa.statuses.NOT_IMPLEMENTED
    );
  });
});
