import { afterAll, beforeEach, describe, expect, mock, test } from "bun:test";
import { renderToStaticMarkup } from "react-dom/server";
import { NextIntlClientProvider } from "next-intl";
import en from "@/locales/en.json";
import type { RequirementListResponse } from "../schemas";

// The requirement list read is a stand-in; the inversion, the chips and the
// messages are real.
let list: { data?: { data: RequirementListResponse[] }; isPending: boolean; isError: boolean };

const actualSoa = { ...(await import("../hooks/use-statement-of-applicability")) };
const actualNavigation = { ...(await import("@oba/shared/libs/i18n/navigation")) };

mock.module("../hooks/use-statement-of-applicability", () => ({
  ...actualSoa,
  useRequirements: () => list,
}));
mock.module("@oba/shared/libs/i18n/navigation", () => ({
  ...actualNavigation,
  Link: ({
    children,
    href,
    title,
  }: {
    children: React.ReactNode;
    href: string;
    title?: string;
  }) => (
    <a href={href} title={title}>
      {children}
    </a>
  ),
}));
afterAll(() => {
  mock.module("../hooks/use-statement-of-applicability", () => actualSoa);
  mock.module("@oba/shared/libs/i18n/navigation", () => actualNavigation);
});

const { ControlRequirementChips } = await import("./control-requirement-chips");

function requirement(code: string, title: string, controlIds: string[]): RequirementListResponse {
  return {
    id: `r-${code}`,
    code,
    title,
    controls: controlIds.map((id) => ({ id, key: id, name: id, outcome: "PASS" })),
  } as unknown as RequirementListResponse;
}

function render(controlId: string): string {
  return renderToStaticMarkup(
    <NextIntlClientProvider locale="en" messages={en} timeZone="UTC">
      <ControlRequirementChips controlId={controlId} />
    </NextIntlClientProvider>
  );
}

const t = en.compliance.controls;

beforeEach(() => {
  list = {
    data: {
      data: [
        requirement("A.5.17", "Authentication information", ["c1"]),
        requirement("A.8.5", "Secure authentication", ["c1"]),
      ],
    },
    isPending: false,
    isError: false,
  };
});

describe("ControlRequirementChips", () => {
  test("links each requirement the control meets, with its title on hover", () => {
    const html = render("c1");
    expect(html).toContain(
      'href="/compliance/requirements/A.5.17" title="Authentication information">A.5.17</a>'
    );
    expect(html).toContain('href="/compliance/requirements/A.8.5"');
    expect(html.indexOf("A.5.17")).toBeLessThan(html.indexOf("A.8.5"));
  });

  test("a control without a requirement says so", () => {
    const html = render("c84");
    expect(html).toContain(t.noRequirement);
    expect(html).not.toContain("<a");
  });

  test("a loading list shows a placeholder and a failed one says so", () => {
    list = { isPending: true, isError: false };
    expect(render("c1")).toContain('aria-busy="true"');
    list = { isPending: false, isError: true };
    expect(render("c1")).toContain(t.requirementsUnavailable);
  });
});
