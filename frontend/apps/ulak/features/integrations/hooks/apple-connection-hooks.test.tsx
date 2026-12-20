import { afterAll, beforeEach, describe, expect, mock, test } from "bun:test";
import { renderToStaticMarkup } from "react-dom/server";
import { ApiError } from "@oba/shared/api/axios";
import { APPLE_CONNECTION_KEYS } from "./query-keys";

// Each hook is rendered once with React Query replaced by a recorder, as in
// the Azure hook tests, so the test reads which caches a write refreshes and
// which toast the user sees.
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

const hooks = await import("./use-apple-connections");

const ORG = "org-1";
const LIST = APPLE_CONNECTION_KEYS.list(ORG);
const exists = new ApiError("Exists", { status: 409, code: "APL_STA_001" });
const forbidden = new ApiError("Insufficient role", { status: 403, code: "ORG_SEC_003" });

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

describe("Apple connection query", () => {
  test("the list is keyed by the organization and waits for it", () => {
    expect(build<QueryOptions>(() => hooks.useAppleConnections(ORG))).toMatchObject({
      queryKey: LIST,
      enabled: true,
    });
    expect(build<QueryOptions>(() => hooks.useAppleConnections(null)).enabled).toBe(false);
  });
});

describe("create step", () => {
  test("a created connection refreshes the list and says so", async () => {
    await build<MutationOptions>(() => hooks.useCreateAppleConnection(ORG)).onSuccess(
      undefined,
      undefined as never
    );

    expect(toasts).toEqual([{ kind: "success", message: "createSuccess" }]);
    expect(invalidated).toEqual([LIST]);
  });

  test("a connection another admin created first is explained and loaded", async () => {
    await build<MutationOptions>(() => hooks.useCreateAppleConnection(ORG)).onError(
      exists,
      undefined as never
    );

    expect(toasts).toEqual([{ kind: "error", message: "errors.APL_STA_001" }]);
    expect(invalidated).toEqual([LIST]);
  });

  test("any other refusal shows the client's message and refreshes nothing", async () => {
    await build<MutationOptions>(() => hooks.useCreateAppleConnection(ORG)).onError(
      forbidden,
      undefined as never
    );

    expect(toasts).toEqual([{ kind: "error", message: "Insufficient role" }]);
    expect(invalidated).toEqual([]);
  });
});
