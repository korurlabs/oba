import { afterAll, beforeEach, describe, expect, mock, test } from "bun:test";
import { renderToStaticMarkup } from "react-dom/server";
import { NextIntlClientProvider } from "next-intl";
import en from "@/locales/en.json";
import type { PolicyListResponse } from "../schemas";
import { makePolicyRow } from "../testing/make-policy";

// Who the reader is, the filters and the policies that come back are
// stand-ins; the register, its columns, the access rule and the messages are
// real. The two dialogs are replaced by markers that show whether the
// register mounted them, and the redirect of old panel links is left out.
let role: "OWNER" | "ADMIN" | "MEMBER";
let policies: PolicyListResponse[];
let queryState: "ready" | "loading" | "error";
let filters: { search: string | null };

const actualGetMe = { ...(await import("@oba/shared/features/users/hooks/use-get-me")) };
const actualPolicies = { ...(await import("../hooks/use-policies")) };
const actualNavigation = { ...(await import("@oba/shared/libs/i18n/navigation")) };
const actualNuqs = { ...(await import("nuqs")) };
const actualDialog = { ...(await import("./policy-dialog")) };
const actualRedirect = { ...(await import("../hooks/use-legacy-selected-redirect")) };
const actualDelete = { ...(await import("./register-delete-dialog")) };

mock.module("@oba/shared/features/users/hooks/use-get-me", () => ({
  ...actualGetMe,
  useGetMe: () => ({
    data: {
      data: {
        defaultOrganizationId: "org-1",
        organizations: [{ id: "org-1", name: "Org", role }],
      },
    },
  }),
}));
mock.module("../hooks/use-policies", () => ({
  ...actualPolicies,
  usePolicies: () => ({
    data: queryState === "ready" ? { data: policies } : undefined,
    isPending: queryState === "loading",
    isError: queryState === "error",
    isFetching: false,
    refetch: () => Promise.resolve(),
  }),
  useDeletePolicy: () => ({ isPending: false, mutate: () => undefined }),
}));
mock.module("@oba/shared/libs/i18n/navigation", () => ({
  ...actualNavigation,
  Link: ({ children, href }: { children: React.ReactNode; href: string }) => (
    <a href={href}>{children}</a>
  ),
  useRouter: () => ({ push: () => undefined, replace: () => undefined }),
}));
mock.module("nuqs", () => ({
  ...actualNuqs,
  useQueryStates: () => [filters, () => Promise.resolve(new URLSearchParams())],
}));
mock.module("./policy-dialog", () => ({ PolicyDialog: () => <i data-policy-dialog /> }));
mock.module("../hooks/use-legacy-selected-redirect", () => ({
  ...actualRedirect,
  useLegacyPolicyRedirect: () => undefined,
}));
mock.module("./register-delete-dialog", () => ({
  RegisterDeleteDialog: () => <i data-delete-dialog />,
}));
afterAll(() => {
  mock.module("@oba/shared/features/users/hooks/use-get-me", () => actualGetMe);
  mock.module("../hooks/use-policies", () => actualPolicies);
  mock.module("@oba/shared/libs/i18n/navigation", () => actualNavigation);
  mock.module("nuqs", () => actualNuqs);
  mock.module("./policy-dialog", () => actualDialog);
  mock.module("../hooks/use-legacy-selected-redirect", () => actualRedirect);
  mock.module("./register-delete-dialog", () => actualDelete);
});

const { PolicyRegister } = await import("./policy-register");

const t = en.compliance.policies;

function render(): string {
  return renderToStaticMarkup(
    <NextIntlClientProvider locale="en" messages={en} timeZone="UTC">
      <PolicyRegister />
    </NextIntlClientProvider>
  );
}

beforeEach(() => {
  role = "ADMIN";
  queryState = "ready";
  policies = [
    makePolicyRow(),
    makePolicyRow({ id: "policy-2", key: "KPOL-04", title: "Backup policy" }),
  ];
  filters = { search: null };
});

describe("PolicyRegister write controls", () => {
  test.each(["OWNER", "ADMIN"] as const)("an organization %s can add, edit and delete", (r) => {
    role = r;
    const html = render();
    expect(html).toContain(`>${t.add}<`);
    expect(html).not.toContain(t.readOnly);
    expect(html).toContain(`aria-label="${t.editTitle.replace("{key}", "KPOL-03")}"`);
    expect(html).toContain(`aria-label="${t.deleteTitle.replace("{key}", "KPOL-03")}"`);
    expect(html).toContain("data-policy-dialog");
    expect(html).toContain("data-delete-dialog");
  });

  test("a member reads: no add, row actions or dialogs", () => {
    role = "MEMBER";
    const html = render();
    expect(html).toContain(t.readOnly);
    expect(html).not.toContain(`>${t.add}<`);
    expect(html).not.toContain(t.editTitle.replace("{key}", "KPOL-03"));
    expect(html).not.toContain(t.deleteTitle.replace("{key}", "KPOL-03"));
    expect(html).not.toContain("data-policy-dialog");
    expect(html).not.toContain("data-delete-dialog");
    expect(html).toContain("Access control policy");
  });

  test("each title links to the policy's page", () => {
    const html = render();
    expect(html).toContain('href="/compliance/policies/KPOL-03"');
    expect(html).toContain('href="/compliance/policies/KPOL-04"');
  });
});

describe("PolicyRegister states", () => {
  test("lists the policies with their keys and titles", () => {
    const html = render();
    expect(html).toContain("KPOL-03");
    expect(html).toContain("Backup policy");
  });

  test("an empty register invites the first policy", () => {
    policies = [];
    const html = render();
    expect(html).toContain(t.empty);
    expect(html).toContain(t.emptyDescription);
    expect(html).not.toContain(t.filter.clear);
  });

  test("an empty searched register offers to clear the filters", () => {
    policies = [];
    filters.search = "vendor";
    const html = render();
    expect(html).toContain(t.emptyFiltered);
    expect(html).toContain(t.filter.clear);
  });

  test("a failed load shows the error instead of the table", () => {
    queryState = "error";
    const html = render();
    expect(html).toContain(en.compliance.register.loadError);
    expect(html).not.toContain("KPOL-03");
  });
});
