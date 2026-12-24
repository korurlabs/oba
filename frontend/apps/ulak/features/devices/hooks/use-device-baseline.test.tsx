import { afterAll, beforeEach, describe, expect, mock, test } from "bun:test";
import { renderToStaticMarkup } from "react-dom/server";
import { ApiError } from "@oba/shared/api/axios";
import { DEVICE_KEYS } from "./query-keys";

// React Query is replaced by a recorder: the hooks hand their options back,
// and the test runs them as React Query does after a request, so it reads
// which caches a save refreshes and which toast the user sees.
type Key = readonly unknown[];
type MutationOptions = {
  onSuccess: (data: unknown, variables: never) => unknown;
  onError: (error: Error, variables: never) => unknown;
};
type QueryOptions = { queryKey: Key; enabled: boolean };

const invalidated: Key[] = [];
const toasts: { kind: string; message: string }[] = [];

const queryClient = {
  invalidateQueries: ({ queryKey }: { queryKey: Key }) => {
    invalidated.push(queryKey);
    return Promise.resolve();
  },
};

const actualQuery = { ...(await import("@tanstack/react-query")) };
const actualIntl = { ...(await import("next-intl")) };
const actualSonner = { ...(await import("sonner")) };

mock.module("@tanstack/react-query", () => ({
  ...actualQuery,
  useQueryClient: () => queryClient,
  useQuery: (options: unknown) => options,
  useMutation: (options: MutationOptions) => options,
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

const hooks = await import("./use-device-baseline");

const ORG = "org-1";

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

describe("useDeviceBaseline", () => {
  test("is keyed by the organization and waits for it", () => {
    expect(build<QueryOptions>(() => hooks.useDeviceBaseline(ORG))).toMatchObject({
      queryKey: DEVICE_KEYS.baseline(ORG),
      enabled: true,
    });
    expect(build<QueryOptions>(() => hooks.useDeviceBaseline(null)).enabled).toBe(false);
  });
});

describe("useUpdateDeviceBaseline", () => {
  test("a save confirms and refetches the baseline", async () => {
    const options = build<MutationOptions>(() => hooks.useUpdateDeviceBaseline(ORG));

    await options.onSuccess({}, undefined as never);

    expect(toasts).toEqual([{ kind: "success", message: "saveSuccess" }]);
    expect(invalidated).toEqual([DEVICE_KEYS.baseline(ORG)]);
  });

  test("a stale version says another owner changed it and reloads the stored baseline", async () => {
    const options = build<MutationOptions>(() => hooks.useUpdateDeviceBaseline(ORG));

    await options.onError(
      new ApiError("Conflict", { status: 409, code: "DEV_STA_005" }),
      undefined as never
    );

    expect(toasts).toEqual([{ kind: "error", message: "versionOutdated" }]);
    expect(invalidated).toEqual([DEVICE_KEYS.baseline(ORG)]);
  });

  test("any other refusal shows the API's message and keeps the form as typed", async () => {
    const options = build<MutationOptions>(() => hooks.useUpdateDeviceBaseline(ORG));

    await options.onError(
      new ApiError("Screen lock out of range", { status: 422, code: "GEN_VAL_001" }),
      undefined as never
    );
    await options.onError(new Error(""), undefined as never);

    expect(toasts).toEqual([
      { kind: "error", message: "Screen lock out of range" },
      { kind: "error", message: "saveError" },
    ]);
    expect(invalidated).toEqual([]);
  });
});
