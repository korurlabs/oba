import { afterAll, beforeEach, describe, expect, mock, test } from "bun:test";
import type { ReactNode } from "react";
import { renderToStaticMarkup } from "react-dom/server";
import { NextIntlClientProvider } from "next-intl";
import { SidebarMenu, SidebarProvider } from "@oba/ui/sky/sidebar";
import en from "@/locales/en.json";

// Only the route is a stand-in; the group, the real collapsible and the
// messages are real.
let pathname: string;

const actualNavigation = { ...(await import("@oba/shared/libs/i18n/navigation")) };

mock.module("@oba/shared/libs/i18n/navigation", () => ({
  ...actualNavigation,
  usePathname: () => pathname,
  useRouter: () => ({ prefetch: () => undefined }),
  Link: ({ href, children }: { href: string; children?: ReactNode }) => (
    <a href={href}>{children}</a>
  ),
}));

afterAll(() => {
  mock.module("@oba/shared/libs/i18n/navigation", () => actualNavigation);
});

const { ComplianceNavItem, isComplianceChildActive } = await import("./sidebar-compliance-nav");

function markup(): string {
  return renderToStaticMarkup(
    <NextIntlClientProvider locale="en" messages={en} timeZone="UTC">
      <SidebarProvider>
        <SidebarMenu>
          <ComplianceNavItem />
        </SidebarMenu>
      </SidebarProvider>
    </NextIntlClientProvider>
  );
}

const sidebar = en.sidebar;

beforeEach(() => {
  pathname = "/home";
});

describe("ComplianceNavItem", () => {
  test.each(["/compliance", "/compliance/controls", "/compliance/requirements"])(
    "starts open on %s, showing its pages",
    (path) => {
      pathname = path;
      const html = markup();
      expect(html).toContain('aria-expanded="true"');
      expect(html).toContain('href="/compliance/controls"');
      expect(html).toContain('href="/compliance/requirements"');
      expect(html).toContain(`<span>${sidebar.complianceRequirements}</span>`);
    }
  );

  test("fills the page in view only, and colours the row above it", () => {
    pathname = "/compliance/controls";
    const html = markup();
    const row = html.match(/<button[^>]*data-sidebar="menu-button"[^>]*>/)?.[0] ?? "";
    expect(row).toContain('data-child-active="true"');
    expect(row).toContain('data-active="false"');
    pathname = "/home";
    expect(markup()).toContain('data-child-active="false"');
  });

  test("lists the pages in the order of the audit chain", () => {
    pathname = "/compliance";
    const html = markup();
    const order = [
      'href="/compliance"',
      'href="/compliance/assets"',
      'href="/compliance/risks"',
      'href="/compliance/requirements"',
      'href="/compliance/policies"',
      'href="/compliance/controls"',
      'href="/compliance/evidence"',
    ].map((href) => html.indexOf(href));
    expect(order.every((index) => index >= 0)).toBe(true);
    expect([...order].sort((a, b) => a - b)).toEqual(order);
  });

  test("every page has its label and hint in EN, TR and NL", async () => {
    const keys = [
      "complianceScore",
      "complianceScoreHint",
      "complianceAssets",
      "complianceAssetsHint",
      "complianceRisks",
      "complianceRisksHint",
      "complianceRequirements",
      "complianceRequirementsHint",
      "compliancePolicies",
      "compliancePoliciesHint",
      "complianceControls",
      "complianceControlsHint",
      "complianceEvidence",
      "complianceEvidenceHint",
    ];
    for (const locale of ["en", "tr", "nl"]) {
      const messages = (await import(`@/locales/${locale}.json`)).default as {
        sidebar: Record<string, string>;
      };
      for (const key of keys) expect(messages.sidebar[key]?.length ?? 0).toBeGreaterThan(0);
    }
    expect(sidebar.complianceRequirementsHint).toContain("SoA");
  });

  test("starts closed elsewhere, with only the group row", () => {
    const html = markup();
    expect(html).toContain('aria-expanded="false"');
    expect(html).toContain(`<span>${sidebar.compliance}</span>`);
    expect(html).not.toContain('href="/compliance/controls"');
    expect(html).not.toContain('href="/compliance/requirements"');
  });

  test("a path that only starts with the same letters does not open it", () => {
    pathname = "/compliance-archive";
    expect(markup()).toContain('aria-expanded="false"');
  });
});

describe("isComplianceChildActive", () => {
  test("Score is active only on its own route", () => {
    expect(isComplianceChildActive("/compliance", "/compliance")).toBe(true);
    expect(isComplianceChildActive("/compliance/requirements", "/compliance")).toBe(false);
  });

  test("Requirements and Controls are active on their route and below it", () => {
    expect(isComplianceChildActive("/compliance/controls", "/compliance/controls")).toBe(true);
    expect(isComplianceChildActive("/compliance/requirements", "/compliance/requirements")).toBe(
      true
    );
    expect(isComplianceChildActive("/compliance/requirements/x", "/compliance/requirements")).toBe(
      true
    );
    expect(isComplianceChildActive("/compliance/requirements", "/compliance/controls")).toBe(false);
  });
});
