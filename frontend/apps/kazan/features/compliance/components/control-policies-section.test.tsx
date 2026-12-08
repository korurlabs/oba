import { afterAll, beforeEach, describe, expect, mock, test } from "bun:test";
import { renderToStaticMarkup } from "react-dom/server";
import { NextIntlClientProvider } from "next-intl";
import en from "@/locales/en.json";
import type { PolicyListResponse } from "../schemas";
import { makePolicyRow } from "../testing/make-policy";

// The policy read is a stand-in; the section, its links and the messages are real.
let state: "loading" | "error" | "ready";
let policies: PolicyListResponse[];
let requestedFor: string | undefined;

const actualPolicies = { ...(await import("../hooks/use-policies")) };
const actualNavigation = { ...(await import("@oba/shared/libs/i18n/navigation")) };
mock.module("../hooks/use-policies", () => ({
  ...actualPolicies,
  usePoliciesOfControl: (controlId: string | undefined) => {
    requestedFor = controlId;
    return {
      data: state === "ready" ? { data: policies } : undefined,
      isPending: state === "loading",
      isError: state === "error",
      isFetching: false,
      refetch: () => Promise.resolve(),
    };
  },
}));
mock.module("@oba/shared/libs/i18n/navigation", () => ({
  ...actualNavigation,
  Link: ({ children, href }: { children: React.ReactNode; href: string }) => (
    <a href={href}>{children}</a>
  ),
}));
afterAll(() => {
  mock.module("../hooks/use-policies", () => actualPolicies);
  mock.module("@oba/shared/libs/i18n/navigation", () => actualNavigation);
});

const { ControlPoliciesSection } = await import("./control-policies-section");

const t = en.compliance.policies.covering;

function render(): string {
  return renderToStaticMarkup(
    <NextIntlClientProvider locale="en" messages={en} timeZone="UTC">
      <ControlPoliciesSection controlId="control-1" />
    </NextIntlClientProvider>
  );
}

beforeEach(() => {
  state = "ready";
  policies = [];
  requestedFor = undefined;
});

describe("ControlPoliciesSection", () => {
  test("reads the policies of the control it is given", () => {
    render();
    expect(requestedFor).toBe("control-1");
  });

  test("loading shows placeholders, no empty text and no error", () => {
    state = "loading";
    const html = render();
    expect(html).toContain(t.title);
    expect(html).toContain('aria-busy="true"');
    expect(html).not.toContain(t.empty);
    expect(html).not.toContain(en.compliance.register.loadError);
  });

  test("a failed read shows the error with a retry", () => {
    state = "error";
    const html = render();
    expect(html).toContain(en.compliance.register.loadError);
    expect(html).not.toContain(t.empty);
  });

  test("no covering policy shows the empty text", () => {
    const html = render();
    expect(html).toContain(t.empty);
    expect(html).not.toContain("<ul");
  });

  test("each covering policy links to its panel in the register", () => {
    policies = [
      makePolicyRow(),
      makePolicyRow({ id: "policy 2", key: "KPOL-04", title: "Backup policy" }),
    ];
    const html = render();
    expect(html).toContain('href="/compliance/policies?selected=policy-1"');
    expect(html).toContain('href="/compliance/policies?selected=policy%202"');
    expect(html).toContain("KPOL-03");
    expect(html).toContain("Access control policy");
    expect(html).toContain("Backup policy");
    expect(html).not.toContain(t.empty);
  });
});
