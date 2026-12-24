import { afterAll, beforeEach, describe, expect, mock, test } from "bun:test";
import { renderToStaticMarkup } from "react-dom/server";
import { ApiError } from "@oba/shared/api/axios";
import { CLOUDFLARE_CONNECTION_KEYS } from "./query-keys";

// Each hook is rendered once with React Query replaced by a recorder, as in
// the Apple hook tests. The API calls are recorders too, so the test reads
// what each write sends, which caches it refreshes and which toast it shows.
type Key = readonly unknown[];
type MutationOptions = {
  mutationFn: (variables: never) => Promise<unknown>;
  onSuccess: (data: unknown, variables: never) => unknown;
  onError: (error: Error, variables: never) => unknown;
};
type QueryOptions = { queryKey: Key; enabled: boolean };

const invalidated: Key[] = [];
const toasts: { kind: string; message: string }[] = [];
const sent: unknown[][] = [];

const queryClient = {
  invalidateQueries: ({ queryKey }: { queryKey: Key }) => {
    invalidated.push(queryKey);
    return Promise.resolve();
  },
};

const actualQuery = { ...(await import("@tanstack/react-query")) };
const actualIntl = { ...(await import("next-intl")) };
const actualSonner = { ...(await import("sonner")) };
const actualApi = { ...(await import("../api")) };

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
mock.module("../api", () => ({
  ...actualApi,
  createCloudflareConnection: async (...args: unknown[]) => sent.push(["create", ...args]),
  updateCloudflareConnection: async (...args: unknown[]) => sent.push(["update", ...args]),
  deleteCloudflareConnection: async (...args: unknown[]) => sent.push(["delete", ...args]),
}));

afterAll(() => {
  mock.module("@tanstack/react-query", () => actualQuery);
  mock.module("next-intl", () => actualIntl);
  mock.module("sonner", () => actualSonner);
  mock.module("../api", () => actualApi);
});

const hooks = await import("./use-cloudflare-connections");

const ORG = "org-1";
const LIST = CLOUDFLARE_CONNECTION_KEYS.list(ORG);
const DATA = { teamDomain: "korur.cloudflareaccess.com", audTag: "a".repeat(64) };
const exists = new ApiError("Exists", { status: 409, code: "CFL_STA_001" });
const taken = new ApiError("Taken", { status: 409, code: "CFL_STA_002" });
const outdated = new ApiError("Outdated", { status: 409, code: "CFL_STA_003" });
const notFound = new ApiError("Not found", { status: 404, code: "CFL_NOT_001" });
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
  sent.length = 0;
});

describe("Cloudflare connection query", () => {
  test("the list is keyed by the organization and waits for it", () => {
    expect(build<QueryOptions>(() => hooks.useCloudflareConnections(ORG))).toMatchObject({
      queryKey: LIST,
      enabled: true,
    });
    expect(build<QueryOptions>(() => hooks.useCloudflareConnections(null)).enabled).toBe(false);
  });
});

describe("Cloudflare connection writes", () => {
  test("each write sends its values for the organization", async () => {
    await build<MutationOptions>(() => hooks.useCreateCloudflareConnection(ORG)).mutationFn(
      DATA as never
    );
    await build<MutationOptions>(() => hooks.useUpdateCloudflareConnection(ORG)).mutationFn({
      connectionId: "c-1",
      data: { ...DATA, version: 2 },
    } as never);
    await build<MutationOptions>(() => hooks.useDeleteCloudflareConnection(ORG)).mutationFn(
      "c-1" as never
    );

    expect(sent).toEqual([
      ["create", ORG, DATA],
      ["update", ORG, "c-1", { ...DATA, version: 2 }],
      ["delete", ORG, "c-1"],
    ]);
  });

  test("each success says so and refreshes the list", async () => {
    await build<MutationOptions>(() => hooks.useCreateCloudflareConnection(ORG)).onSuccess(
      undefined,
      undefined as never
    );
    await build<MutationOptions>(() => hooks.useUpdateCloudflareConnection(ORG)).onSuccess(
      undefined,
      undefined as never
    );
    await build<MutationOptions>(() => hooks.useDeleteCloudflareConnection(ORG)).onSuccess(
      undefined,
      undefined as never
    );

    expect(toasts.map((toast) => toast.message)).toEqual([
      "createSuccess",
      "updateSuccess",
      "deleteSuccess",
    ]);
    expect(invalidated).toEqual([LIST, LIST, LIST]);
  });

  test("a change another admin made first is explained and the list reloads", async () => {
    const update = build<MutationOptions>(() => hooks.useUpdateCloudflareConnection(ORG));
    for (const error of [exists, outdated, notFound]) {
      await update.onError(error, undefined as never);
    }

    expect(toasts).toEqual([
      { kind: "error", message: "errors.CFL_STA_001" },
      { kind: "error", message: "errors.CFL_STA_003" },
      { kind: "error", message: "errors.CFL_NOT_001" },
    ]);
    expect(invalidated).toEqual([LIST, LIST, LIST]);
  });

  test("an AUD tag in use is explained and keeps the list", async () => {
    await build<MutationOptions>(() => hooks.useCreateCloudflareConnection(ORG)).onError(
      taken,
      undefined as never
    );

    expect(toasts).toEqual([{ kind: "error", message: "errors.CFL_STA_002" }]);
    expect(invalidated).toEqual([]);
  });

  test("any other refusal shows the client's message", async () => {
    await build<MutationOptions>(() => hooks.useDeleteCloudflareConnection(ORG)).onError(
      forbidden,
      undefined as never
    );

    expect(toasts).toEqual([{ kind: "error", message: "Insufficient role" }]);
    expect(invalidated).toEqual([]);
  });

  test("names the refusals after which the stored connection differs", () => {
    expect([exists, outdated, notFound].every(hooks.isStaleCloudflareError)).toBe(true);
    expect([taken, forbidden, new Error("x")].some(hooks.isStaleCloudflareError)).toBe(false);
  });
});
