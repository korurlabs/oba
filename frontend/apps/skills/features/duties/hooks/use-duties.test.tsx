import { afterAll, beforeAll, beforeEach, describe, expect, mock, test } from "bun:test";
import { renderToStaticMarkup } from "react-dom/server";

import { SkillsApiError } from "@/lib/api/errors";

import type { DutyCreateRequest, DutyDetailResponse } from "../schemas";

// The hooks run for real; the query library and the API are replaced, so the test
// sees what each hook sends and reloads. The mocks are set around this file's tests
// only, because other test files replace the same modules.
const calls: unknown[][] = [];
const ANSWER = { data: { id: "duty-9" } };
let failWith: Error | null = null;
let invalidated: unknown[][] = [];

const record =
  (name: string) =>
  async (...args: unknown[]) => {
    calls.push([name, ...args]);
    if (failWith !== null) throw failWith;
    return ANSWER;
  };

type MutationOptions = {
  mutationFn: (args: unknown) => Promise<unknown>;
  onSuccess: (result: unknown, args: unknown) => Promise<unknown>;
  onError: (error: unknown, args: unknown) => Promise<unknown>;
};

/** Runs a mutation as the query library does: the function, then onSuccess or onError. */
const fakeMutation = (options: MutationOptions) => ({
  mutateAsync: async (args: unknown) => {
    try {
      const result = await options.mutationFn(args);
      await options.onSuccess(result, args);
      return result;
    } catch (error: unknown) {
      await options.onError(error, args);
      throw error;
    }
  },
});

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
    useQuery: (options: unknown) => options,
    useMutation: fakeMutation,
    useQueryClient: () => ({
      invalidateQueries: async ({ queryKey }: { queryKey: readonly unknown[] }) =>
        void invalidated.push([...queryKey]),
    }),
  }));
  mock.module("../api", () => ({
    listDuties: record("list"),
    getDuty: record("get"),
    listDutyJournal: record("journal"),
    createDuty: record("create"),
    updateDuty: record("update"),
    startDuty: record("start"),
    stopDuty: record("stop"),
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

const { useDuties, useDuty, useDutyAction, useDutyJournal, useSaveDuty } =
  await import("./use-duties");

/** What the replaced `useQuery` returns: the options the hook gave it. */
type QueryOptions = {
  queryKey: unknown[];
  queryFn: () => Promise<unknown>;
  enabled?: boolean;
  placeholderData: (rows: unknown, query?: { queryKey: unknown[] }) => unknown;
};

function render<T>(useHook: () => unknown): T {
  let found: unknown;
  function Probe() {
    found = useHook();
    return null;
  }
  renderToStaticMarkup(<Probe />);
  return found as T;
}

beforeEach(() => {
  calls.length = 0;
  failWith = null;
  invalidated = [];
});

describe("duty reads", () => {
  test("a new page keeps the old rows only within the same organization", async () => {
    const query = render<QueryOptions>(() => useDuties({ page: 2, amount: 25 }));
    expect(query.queryKey).toEqual(["duties", "org-1", "list", { page: 2, amount: 25 }]);
    await query.queryFn();
    expect(calls).toEqual([["list", { page: 2, amount: 25 }]]);

    const rows = { data: [] };
    expect(query.placeholderData(rows, { queryKey: ["duties", "org-1", "list"] })).toBe(rows);
    expect(query.placeholderData(rows, { queryKey: ["duties", "org-2", "list"] })).toBeUndefined();
    expect(query.placeholderData(undefined, undefined)).toBeUndefined();
  });

  test("the detail reads one duty, and nothing without an id", async () => {
    const query = render<QueryOptions>(() => useDuty("duty-1"));
    expect(query.queryKey).toEqual(["duties", "org-1", "detail", "duty-1"]);
    expect(query.enabled).toBe(true);
    await query.queryFn();
    expect(calls).toEqual([["get", "duty-1"]]);
    expect(render<QueryOptions>(() => useDuty("")).enabled).toBe(false);
  });

  test("the journal reads one page of one duty, and nothing without an id", async () => {
    const params = { page: 2, amount: 25 };
    const query = render<QueryOptions>(() => useDutyJournal("duty-1", params));
    expect(query.queryKey).toEqual(["duties", "org-1", "journal", "duty-1", params]);
    expect(query.enabled).toBe(true);
    await query.queryFn();
    expect(calls).toEqual([["journal", "duty-1", params]]);
    expect(render<QueryOptions>(() => useDutyJournal("", params)).enabled).toBe(false);
  });

  test("a new journal page keeps the old entries only for the same duty and organization", () => {
    const query = render<QueryOptions>(() => useDutyJournal("duty-1", { page: 2, amount: 25 }));
    const rows = { data: [] };
    const after = (organizationId: string, dutyId: string) =>
      query.placeholderData(rows, {
        queryKey: ["duties", organizationId, "journal", dutyId, { page: 1, amount: 25 }],
      });

    expect(after("org-1", "duty-1")).toBe(rows);
    expect(after("org-1", "duty-2")).toBeUndefined();
    expect(after("org-2", "duty-1")).toBeUndefined();
    expect(query.placeholderData(undefined, undefined)).toBeUndefined();
  });
});

const reference = { id: "ref-1", name: "Sample" };
const duty: DutyDetailResponse = {
  id: "duty-1",
  name: "Sample duty",
  status: "PAUSED",
  agent: reference,
  namedUser: reference,
  repository: reference,
  workflowName: "sample-workflow",
  maxRunsPerDay: 1,
  maxTicketStartsPerWeek: 2,
  startTime: "06:30",
  goal: "Sample goal",
  version: 7,
};
const DUTIES = ["duties", "org-1"];

describe("useDutyAction", () => {
  const RUNS = ["agent-runs", "org-1"];

  // The start sends the version alone, never the whole duty; only a stop can end a run.
  const cases = [
    { action: "start", sent: ["start", "duty-1", { version: 7 }], reloaded: [DUTIES] },
    { action: "stop", sent: ["stop", "duty-1"], reloaded: [DUTIES, RUNS] },
  ] as const;

  for (const { action, sent, reloaded } of cases) {
    const send = () =>
      render<ReturnType<typeof useDutyAction>>(useDutyAction).mutateAsync({ action, duty });

    test(`a ${action} sends its request and reloads what it changed`, async () => {
      await send();
      expect(calls).toEqual([[...sent]]);
      expect(invalidated).toEqual([...reloaded]);
    });

    test(`a refused ${action} reaches the caller, is logged and reloads the same`, async () => {
      const warn = console.warn;
      const logged: unknown[][] = [];
      console.warn = (...args: unknown[]) => void logged.push(args);
      try {
        failWith = new SkillsApiError("Conflict", 409, "SKL_DTY_002");
        await expect(send()).rejects.toBe(failWith);
        expect(logged).toEqual([[`[duties] ${action} refused`, failWith]]);
        expect(invalidated).toEqual([...reloaded]);
      } finally {
        console.warn = warn;
      }
    });
  }
});

describe("useSaveDuty", () => {
  const data: DutyCreateRequest = {
    name: "New name",
    goal: "New goal",
    workflowName: "new-workflow",
    maxRunsPerDay: 3,
    maxTicketStartsPerWeek: 4,
    agentUserId: "u-1",
    namedUserId: "u-2",
    repositoryId: "r-1",
    startTime: "07:45",
  };

  const cases = [
    { action: "create", variables: { data }, sent: ["create", data] },
    {
      action: "update",
      variables: { duty, data },
      sent: ["update", "duty-1", { ...data, version: 7 }],
    },
  ];

  for (const { action, variables, sent } of cases) {
    const save = () => render<ReturnType<typeof useSaveDuty>>(useSaveDuty).mutateAsync(variables);

    // A save ends no run, so the runs are not read again.
    test(`${action} sends its request, returns the answer and reloads only the duties`, async () => {
      expect<unknown>(await save()).toBe(ANSWER);
      expect(calls).toEqual([sent]);
      expect(invalidated).toEqual([DUTIES]);
    });

    test(`a refused ${action} reaches the caller, is logged and reloads the duties`, async () => {
      const warn = console.warn;
      const logged: unknown[][] = [];
      console.warn = (...args: unknown[]) => void logged.push(args);
      try {
        failWith = new SkillsApiError("Conflict", 409, "SKL_DTY_002");
        await expect(save()).rejects.toBe(failWith);
        expect(logged).toEqual([[`[duties] ${action} refused`, failWith]]);
        expect(invalidated).toEqual([DUTIES]);
      } finally {
        console.warn = warn;
      }
    });
  }
});
