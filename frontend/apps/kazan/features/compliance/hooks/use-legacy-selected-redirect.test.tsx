import { afterAll, beforeEach, describe, expect, mock, test } from "bun:test";
import { renderToStaticMarkup } from "react-dom/server";
import { NextIntlClientProvider } from "next-intl";
import { ApiError } from "@oba/shared/api/axios";
import en from "@/locales/en.json";
import { POLICY_ERROR_CODES, type PolicyDetailResponse } from "../schemas";

// The URL value, the policy read, the router and the toasts are stand-ins,
// and effects run while rendering, since a server render runs none; the hook
// and the messages are real.
let selected: string | null;
let clearedTo: (string | null)[];
let replacedWith: string[];
let errors: string[];
let policyRead: { data?: { data: PolicyDetailResponse }; error: Error | null };

const actualReact = { ...(await import("react")) };
const actualNuqs = { ...(await import("nuqs")) };
const actualNavigation = { ...(await import("@oba/shared/libs/i18n/navigation")) };
const actualSonner = { ...(await import("sonner")) };
const actualPolicies = { ...(await import("./use-policies")) };

mock.module("react", () => ({
  ...actualReact,
  useEffect: (effect: () => void) => {
    effect();
  },
}));
mock.module("nuqs", () => ({
  ...actualNuqs,
  useQueryState: () => [
    selected,
    (value: string | null) => {
      clearedTo.push(value);
      return Promise.resolve(new URLSearchParams());
    },
  ],
}));
mock.module("@oba/shared/libs/i18n/navigation", () => ({
  ...actualNavigation,
  useRouter: () => ({
    push: () => undefined,
    replace: (href: string) => replacedWith.push(href),
  }),
}));
mock.module("sonner", () => ({
  ...actualSonner,
  toast: { ...actualSonner.toast, error: (message: string) => errors.push(message) },
}));
mock.module("./use-policies", () => ({
  ...actualPolicies,
  usePolicyDetail: (policyId: string | null) => (policyId ? policyRead : { error: null }),
}));
afterAll(() => {
  mock.module("react", () => actualReact);
  mock.module("nuqs", () => actualNuqs);
  mock.module("@oba/shared/libs/i18n/navigation", () => actualNavigation);
  mock.module("sonner", () => actualSonner);
  mock.module("./use-policies", () => actualPolicies);
});

const { useLegacyPolicyRedirect } = await import("./use-legacy-selected-redirect");

const POLICY_ID = "3f2b8c1e-6d4a-4f7b-9c2e-1a5d8e9f0b7c";

function Probe() {
  useLegacyPolicyRedirect();
  return null;
}

function render() {
  renderToStaticMarkup(
    <NextIntlClientProvider locale="en" messages={en} timeZone="UTC">
      <Probe />
    </NextIntlClientProvider>
  );
}

beforeEach(() => {
  selected = null;
  clearedTo = [];
  replacedWith = [];
  errors = [];
  policyRead = { error: null };
});

describe("useLegacyPolicyRedirect", () => {
  test("without a selected policy nothing happens", () => {
    render();
    expect(replacedWith).toEqual([]);
    expect(errors).toEqual([]);
    expect(clearedTo).toEqual([]);
  });

  test("an old panel link goes to the policy's page, by key", () => {
    selected = POLICY_ID;
    policyRead = {
      data: { data: { id: POLICY_ID, key: "KPOL-03" } as PolicyDetailResponse },
      error: null,
    };
    render();
    expect(replacedWith).toEqual(["/compliance/policies/KPOL-03"]);
    expect(errors).toEqual([]);
  });

  test("a policy that is gone says so and clears the link", () => {
    selected = POLICY_ID;
    policyRead = {
      error: new ApiError("not found", { status: 404, code: POLICY_ERROR_CODES.notFound }),
    };
    render();
    expect(replacedWith).toEqual([]);
    expect(errors).toEqual([en.compliance.policies.errors.notFound]);
    expect(clearedTo).toEqual([null]);
  });

  test("a failed read says so and clears the link", () => {
    selected = POLICY_ID;
    policyRead = { error: new Error("network") };
    render();
    expect(errors).toEqual([en.compliance.register.detailLoadError]);
    expect(clearedTo).toEqual([null]);
  });
});
