import { afterAll, beforeEach, describe, expect, mock, test } from "bun:test";
import { renderToStaticMarkup } from "react-dom/server";
import { ApiError } from "@oba/shared/api/axios";
import { EMAIL_POLICY_KEYS } from "./query-keys";

// React Query is replaced by a recorder: `useQuery` and `useMutation` hand
// their options back, so the test runs them the way React Query does.
type Key = readonly unknown[];
type MutationOptions = {
  onSuccess: () => unknown;
  onError: (error: Error) => unknown;
};
type QueryOptions = { queryKey: Key; enabled: boolean };

const invalidated: Key[] = [];
const toasts: { kind: string; message: string }[] = [];

const actualQuery = { ...(await import("@tanstack/react-query")) };
const actualIntl = { ...(await import("next-intl")) };
const actualSonner = { ...(await import("sonner")) };

mock.module("@tanstack/react-query", () => ({
  ...actualQuery,
  useQueryClient: () => ({
    invalidateQueries: ({ queryKey }: { queryKey: Key }) => {
      invalidated.push(queryKey);
      return Promise.resolve();
    },
  }),
  useQuery: (options: unknown) => options,
  useMutation: (options: unknown) => options,
}));
mock.module("next-intl", () => ({
  ...actualIntl,
  useTranslations: () => (key: string) => key,
}));
mock.module("sonner", () => ({
  ...actualSonner,
  toast: {
    success: (message: string) => toasts.push({ kind: "success", message }),
    error: (message: string) => toasts.push({ kind: "error", message }),
  },
}));

afterAll(() => {
  mock.module("@tanstack/react-query", () => actualQuery);
  mock.module("next-intl", () => actualIntl);
  mock.module("sonner", () => actualSonner);
});

const hooks = await import("./use-email-policy");

function build<T>(hook: () => unknown): T {
  let result: unknown;
  function Probe() {
    result = hook();
    return null;
  }
  renderToStaticMarkup(<Probe />);
  return result as T;
}

beforeEach(() => {
  invalidated.length = 0;
  toasts.length = 0;
});

describe("useEmailPolicy", () => {
  test("is keyed by the organization and waits for it", () => {
    expect(build<QueryOptions>(() => hooks.useEmailPolicy("org-1"))).toMatchObject({
      queryKey: EMAIL_POLICY_KEYS.detail("org-1"),
      enabled: true,
    });
    expect(build<QueryOptions>(() => hooks.useEmailPolicy(null)).enabled).toBe(false);
  });

  test("stays off when the caller may not read the rule", () => {
    expect(build<QueryOptions>(() => hooks.useEmailPolicy("org-1", false)).enabled).toBe(false);
  });
});

describe("useUpdateEmailPolicy", () => {
  test("a saved rule says so and refreshes the policy", async () => {
    await build<MutationOptions>(() => hooks.useUpdateEmailPolicy("org-1")).onSuccess();

    expect(toasts).toEqual([{ kind: "success", message: "emailPolicy.updateSuccess" }]);
    expect(invalidated).toEqual([EMAIL_POLICY_KEYS.detail("org-1")]);
  });

  test("a server error shows its message", () => {
    build<MutationOptions>(() => hooks.useUpdateEmailPolicy("org-1")).onError(
      new ApiError("Guest policy needs domains", { status: 422, code: "ORG_VAL_007" }),
    );

    expect(toasts).toEqual([{ kind: "error", message: "Guest policy needs domains" }]);
  });

  test("an error without a message falls back to the generic text", () => {
    build<MutationOptions>(() => hooks.useUpdateEmailPolicy("org-1")).onError(new Error(""));

    expect(toasts).toEqual([{ kind: "error", message: "emailPolicy.updateError" }]);
  });
});
