import { afterAll, beforeAll, beforeEach, describe, expect, mock, test } from "bun:test";
import { renderToStaticMarkup } from "react-dom/server";

import { SkillsApiError } from "@/lib/api/errors";

// The decision hook runs for real; the query library and the API are replaced,
// so the test sees which keys it invalidates. The mocks are set around this
// file's tests only, because other test files replace the same modules for theirs.
let failWith: Error | null = null;
let invalidated: unknown[][] = [];

const recordingClient = {
  invalidateQueries: async (filters?: { queryKey?: readonly unknown[] }) => {
    invalidated.push([...(filters?.queryKey ?? [])]);
  },
};

type Options = {
  mutationFn: (args: never) => Promise<unknown>;
  onSuccess?: (result: unknown, args: never) => Promise<unknown> | unknown;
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

// Copies, not the namespaces: mock.module rewrites a loaded module in place, so the
// afterAll restore would otherwise put the mocks back for the files that run later.
const previous = {
  query: { ...(await import("@tanstack/react-query")) },
  lessonsApi: { ...(await import("../api")) },
  identity: { ...(await import("@/lib/identity/identity-context")) },
};

beforeAll(() => {
  mock.module("@tanstack/react-query", () => ({
    ...previous.query,
    useMutation: fakeMutation,
    useQueryClient: () => recordingClient,
  }));
  mock.module("../api", () => ({
    ...previous.lessonsApi,
    decideLesson: async () => {
      if (failWith !== null) throw failWith;
      return {};
    },
  }));
  mock.module("@/lib/identity/identity-context", () => ({
    ...previous.identity,
    useIdentity: () => ({ organization: { organizationId: "org-1" } }),
  }));
});

afterAll(() => {
  mock.module("@tanstack/react-query", () => previous.query);
  mock.module("../api", () => previous.lessonsApi);
  mock.module("@/lib/identity/identity-context", () => previous.identity);
});

const { useDecideLesson } = await import("./use-lessons");

let decide: ReturnType<typeof useDecideLesson>;

function Probe({ onRender }: { onRender: (found: ReturnType<typeof useDecideLesson>) => void }) {
  onRender(useDecideLesson());
  return null;
}

beforeEach(() => {
  failWith = null;
  invalidated = [];
  renderToStaticMarkup(<Probe onRender={(found) => (decide = found)} />);
});

describe("useDecideLesson", () => {
  test("a decision reloads the lesson, the lists and the filters", async () => {
    await decide.mutateAsync({ lessonId: "l-1", data: { decision: "APPROVE" } });
    expect(invalidated).toEqual([
      ["lessons", "org-1", "detail", "l-1"],
      ["lessons", "org-1", "list"],
      ["lessons", "org-1", "filters"],
    ]);
  });

  test("a refusal reaches the caller and reloads nothing", async () => {
    failWith = new SkillsApiError("Own lesson", 403, "SKL_LSN_002");
    await expect(
      decide.mutateAsync({ lessonId: "l-1", data: { decision: "REJECT", reason: "No" } })
    ).rejects.toBe(failWith);
    expect(invalidated).toEqual([]);
  });
});
