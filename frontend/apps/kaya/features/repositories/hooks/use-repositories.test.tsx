import { afterAll, beforeAll, beforeEach, describe, expect, mock, spyOn, test } from "bun:test";
import { renderToStaticMarkup } from "react-dom/server";

// useCreateRepository runs for real; the query library and the API are replaced,
// so the test sees what the hook posts and which keys it invalidates.
const posted: unknown[] = [];
let invalidated: unknown[][] = [];

type Options = {
  mutationFn: (args: never) => Promise<unknown>;
  onSuccess?: (result: unknown, args: never) => Promise<void> | void;
  onError?: (error: unknown) => Promise<void> | void;
};

/** Runs a mutation as the query library does: the function, then onSuccess or onError. */
function fakeMutation(options: Options) {
  return {
    mutateAsync: async (args: never) => {
      try {
        const result = await options.mutationFn(args);
        await options.onSuccess?.(result, args);
        return result;
      } catch (error: unknown) {
        await options.onError?.(error);
        throw error;
      }
    },
  };
}

let failWith: Error | null = null;

// Copies, not the namespaces: mock.module rewrites a loaded module in place, so the
// afterAll restore would otherwise put the mocks back for the files that run later.
const previous = {
  query: { ...(await import("@tanstack/react-query")) },
  api: { ...(await import("../api")) },
  identity: { ...(await import("@/lib/identity/identity-context")) },
};

beforeAll(() => {
  mock.module("@tanstack/react-query", () => ({
    ...previous.query,
    useMutation: fakeMutation,
    useQueryClient: () => ({
      invalidateQueries: async (filters?: { queryKey?: readonly unknown[] }) => {
        invalidated.push([...(filters?.queryKey ?? [])]);
      },
    }),
  }));
  mock.module("../api", () => ({
    ...previous.api,
    createRepository: async (data: unknown) => {
      posted.push(data);
      if (failWith !== null) throw failWith;
      return { success: true, data: {} };
    },
  }));
  mock.module("@/lib/identity/identity-context", () => ({
    ...previous.identity,
    useIdentity: () => ({ organization: { organizationId: "org-1" } }),
  }));
});

afterAll(() => {
  mock.module("@tanstack/react-query", () => previous.query);
  mock.module("../api", () => previous.api);
  mock.module("@/lib/identity/identity-context", () => previous.identity);
});

const { useCreateRepository } = await import("./use-repositories");

type Created = ReturnType<typeof useCreateRepository>;

let create: Created;

function Probe({ onRender }: { onRender: (found: Created) => void }) {
  onRender(useCreateRepository());
  return null;
}

beforeEach(() => {
  posted.length = 0;
  invalidated = [];
  failWith = null;
  const seen: Created[] = [];
  renderToStaticMarkup(<Probe onRender={(found: Created) => seen.push(found)} />);
  create = seen[0] as Created;
});

describe("useCreateRepository", () => {
  test("posts the request and reloads the repositories and the owners' pack lists", async () => {
    await create.mutateAsync({ remoteUrl: "git@github.com:acme/app.git" });
    expect(posted).toEqual([{ remoteUrl: "git@github.com:acme/app.git" }]);
    expect(invalidated).toEqual([
      ["repositories", "org-1"],
      ["versioned", "org-1", "owners"],
      ["versioned", "org-1", "owners", "packs"],
    ]);
  });

  test("a refusal invalidates nothing, warns and reaches the caller", async () => {
    const warn = spyOn(console, "warn").mockImplementation(() => undefined);
    failWith = new Error("refused");
    try {
      await expect(create.mutateAsync({ remoteUrl: "x" })).rejects.toThrow("refused");
      expect(invalidated).toEqual([]);
      expect(warn).toHaveBeenCalledTimes(1);
    } finally {
      warn.mockRestore();
    }
  });
});
