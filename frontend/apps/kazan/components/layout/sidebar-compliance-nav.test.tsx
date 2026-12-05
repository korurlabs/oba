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
  test.each(["/compliance", "/compliance/controls", "/compliance/soa"])(
    "starts open on %s, showing its three pages",
    (path) => {
      pathname = path;
      const html = markup();
      expect(html).toContain('aria-expanded="true"');
      expect(html).toContain('href="/compliance/controls"');
      expect(html).toContain('href="/compliance/soa"');
      expect(html).toContain(`<span>${sidebar.complianceIso27001}</span>`);
    }
  );

  test("starts closed elsewhere, with only the group row", () => {
    const html = markup();
    expect(html).toContain('aria-expanded="false"');
    expect(html).toContain(`<span>${sidebar.compliance}</span>`);
    expect(html).not.toContain('href="/compliance/controls"');
    expect(html).not.toContain('href="/compliance/soa"');
  });

  test("a path that only starts with the same letters does not open it", () => {
    pathname = "/compliance-archive";
    expect(markup()).toContain('aria-expanded="false"');
  });
});

describe("isComplianceChildActive", () => {
  test("Score is active only on its own route", () => {
    expect(isComplianceChildActive("/compliance", "/compliance")).toBe(true);
    expect(isComplianceChildActive("/compliance/soa", "/compliance")).toBe(false);
  });

  test("Controls and ISO 27001 are active on their route and below it", () => {
    expect(isComplianceChildActive("/compliance/controls", "/compliance/controls")).toBe(true);
    expect(isComplianceChildActive("/compliance/soa", "/compliance/soa")).toBe(true);
    expect(isComplianceChildActive("/compliance/soa/x", "/compliance/soa")).toBe(true);
    expect(isComplianceChildActive("/compliance/soa", "/compliance/controls")).toBe(false);
  });
});
