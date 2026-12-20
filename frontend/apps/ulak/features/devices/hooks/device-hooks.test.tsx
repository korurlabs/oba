import { afterAll, beforeEach, describe, expect, mock, test } from "bun:test";
import { renderToStaticMarkup } from "react-dom/server";
import { DEVICE_KEYS } from "./query-keys";

// React Query is replaced by a recorder: the hooks hand their options back,
// and the test runs them as React Query does after a request, so it reads
// which caches a write refreshes and which toast the user sees.
type Key = readonly unknown[];
type MutationOptions = {
  onSuccess: (data: unknown, variables: never) => unknown;
  onError: (error: Error, variables: never) => unknown;
};
type QueryOptions = { queryKey: Key; enabled: boolean };

const invalidated: Key[] = [];
const removed: Key[] = [];
const toasts: { kind: string; message: string }[] = [];

const queryClient = {
  invalidateQueries: ({ queryKey }: { queryKey: Key }) => {
    invalidated.push(queryKey);
    return Promise.resolve();
  },
  removeQueries: ({ queryKey }: { queryKey: Key }) => {
    removed.push(queryKey);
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

const hooks = await import("./use-device");

const ORG = "org-1";
const ID = "dev-1";
const QUERY = { page: 1, amount: 20, sortBy: "createdAt", sortDirection: "desc" } as const;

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
  removed.length = 0;
  toasts.length = 0;
});

describe("device queries", () => {
  test("the device and its commands are keyed by the organization and wait for it", () => {
    expect(build<QueryOptions>(() => hooks.useDevice(ORG, ID))).toMatchObject({
      queryKey: DEVICE_KEYS.detail(ORG, ID),
      enabled: true,
    });
    expect(build<QueryOptions>(() => hooks.useDeviceCommands(ORG, ID, QUERY))).toMatchObject({
      queryKey: DEVICE_KEYS.commands(ORG, ID, QUERY),
      enabled: true,
    });
    expect(build<QueryOptions>(() => hooks.useDevice(null, ID)).enabled).toBe(false);
  });
});
