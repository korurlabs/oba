import { afterAll, beforeAll, beforeEach, describe, expect, mock, test } from "bun:test";
import { renderToStaticMarkup } from "react-dom/server";

import { SkillsApiError } from "@/lib/api/errors";

import type {
  AgentRunListResponse,
  AgentRunResponse,
  AgentRunStartRequest,
  AgentWorkResponse,
} from "../schemas";

// The write hooks run for real; the query library and the API are replaced,
// so the test sees what each hook sends and which keys it reloads. The mocks
// are set around this file's tests only, because other test files replace
// the same modules.
const BOARD_ID = "board-1";
const TICKET_ID = "ticket-1";

const calls: unknown[][] = [];
let failWith: Error | null = null;
let invalidated: unknown[][] = [];

const done = async (...call: unknown[]) => {
  calls.push(call);
  if (failWith !== null) throw failWith;
  return {};
};

const recordingClient = {
  invalidateQueries: async (filters?: { queryKey?: readonly unknown[] }) => {
    invalidated.push([...(filters?.queryKey ?? [])]);
  },
};

type Options = {
  mutationFn: (args: never) => Promise<unknown>;
  onSuccess?: (result: unknown, args: never) => Promise<unknown> | unknown;
  onError?: (error: unknown, args: never) => Promise<unknown> | unknown;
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
        await options.onError?.(error, args);
        throw error;
      }
    },
  };
}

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
    useQueryClient: () => recordingClient,
  }));
  mock.module("../api", () => ({
    ...previous.api,
    startAgentRun: (boardId: string, ticketId: string, request: AgentRunStartRequest) =>
      done("start", boardId, ticketId, request),
    retryAgentRun: (boardId: string, ticketId: string) => done("retry", boardId, ticketId),
    cancelAgentRun: (boardId: string, ticketId: string, runId: string) =>
      done("cancel", boardId, ticketId, runId),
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

const {
  AGENT_WORK_DECISION_POLL_MS,
  AGENT_WORK_POLL_MS,
  agentRunsRefetchInterval,
  agentWorkRefetchInterval,
  useCancelAgentRun,
  useRetryAgentRun,
  useStartAgentRun,
} = await import("./use-agent-runs");

type Writes = {
  start: ReturnType<typeof useStartAgentRun>;
  retry: ReturnType<typeof useRetryAgentRun>;
  cancel: ReturnType<typeof useCancelAgentRun>;
};

let writes: Writes;

function Probe({ onRender }: { onRender: (found: Writes) => void }) {
  onRender({
    start: useStartAgentRun(BOARD_ID, TICKET_ID),
    retry: useRetryAgentRun(BOARD_ID, TICKET_ID),
    cancel: useCancelAgentRun(BOARD_ID, TICKET_ID),
  });
  return null;
}

beforeEach(() => {
  calls.length = 0;
  failWith = null;
  invalidated = [];
  const seen: Writes[] = [];
  renderToStaticMarkup(<Probe onRender={(found) => seen.push(found)} />);
  writes = seen[0] as Writes;
});

/** A write reloads the ticket's agent work and every plan, since a run moves its AGENT plan. */
const RELOADED = [
  ["agent-runs", "org-1", "ticket", BOARD_ID, TICKET_ID],
  ["plans", "org-1"],
];

describe("what each write sends and reloads", () => {
  /**
   * Start, retry and cancel each call their endpoint with the board, the ticket and their argument,
   * and each reloads the ticket's agent work and the organization's plans.
   */
  test("start, retry and cancel call their endpoint and reload the work and the plans", async () => {
    await writes.start.mutateAsync({ agentUserId: "agent-1" });
    await writes.retry.mutateAsync(undefined);
    await writes.cancel.mutateAsync("run-1");

    expect(calls).toEqual([
      ["start", BOARD_ID, TICKET_ID, { agentUserId: "agent-1" }],
      ["retry", BOARD_ID, TICKET_ID],
      ["cancel", BOARD_ID, TICKET_ID, "run-1"],
    ]);
    expect(invalidated).toEqual([...RELOADED, ...RELOADED, ...RELOADED]);
  });

  /**
   * A refused retry, here 409 SKL_AGW_016 for a run opened meanwhile, rejects with the same error
   * for the control to show, logs one warning, and still reloads the work and the plans, because a
   * refusal usually means the work changed.
   */
  test("a retry refused because another run opened meanwhile reaches the control, is logged and reloads the work and the plans", async () => {
    const warn = console.warn;
    const logged: unknown[][] = [];
    console.warn = (...args: unknown[]) => void logged.push(args);
    try {
      failWith = new SkillsApiError("Conflict", 409, "SKL_AGW_016");
      await expect(writes.retry.mutateAsync(undefined)).rejects.toBe(failWith);
      expect(calls).toEqual([["retry", BOARD_ID, TICKET_ID]]);
      expect(logged.map((entry) => entry[0])).toEqual(["[agent-runs] Retry refused"]);
      expect(invalidated).toEqual(RELOADED);
    } finally {
      console.warn = warn;
    }
  });
});

describe("agentWorkRefetchInterval", () => {
  const NOW = Date.parse("2026-12-01T12:00:00Z");

  function run(overrides: Partial<AgentRunResponse>): AgentRunResponse {
    return {
      id: "run-1",
      ticketId: TICKET_ID,
      agentUserId: "agent-1",
      kind: "PLAN",
      state: "SUCCEEDED",
      waiting: false,
      workflowPath: null,
      releaseNumber: null,
      createdAt: new Date(NOW - 60 * 60 * 1000).toISOString(),
      ...overrides,
    };
  }

  function work(overrides: Partial<AgentWorkResponse> = {}): AgentWorkResponse {
    return {
      runs: [],
      plans: [],
      startableAgents: [],
      ticketKey: "KZN-1",
      ...overrides,
    };
  }

  /**
   * While a run is open, the ticket's agent work is read again every AGENT_WORK_POLL_MS.
   */
  test("reads again while a run is open", () => {
    expect(agentWorkRefetchInterval(work({ runs: [run({ state: "RUNNING" })] }), NOW)).toBe(
      AGENT_WORK_POLL_MS
    );
  });

  /**
   * Right after a plan decision, with no run created since, the work is read again every
   * AGENT_WORK_DECISION_POLL_MS.
   */
  test("reads again sooner right after a decision", () => {
    const decided = work({
      plans: [
        {
          id: "version-1",
          planId: "plan-1",
          versionNumber: 1,
          repositoryFullName: "acme/api",
          content: "Plan",
          sha256: "0".repeat(64),
          fileScope: [],
          reviewState: "APPROVED",
          decidedAt: new Date(NOW - 10 * 1000).toISOString(),
          createdAt: new Date(NOW - 60 * 60 * 1000).toISOString(),
          ticketChanged: false,
        },
      ],
    });
    expect(agentWorkRefetchInterval(decided, NOW)).toBe(AGENT_WORK_DECISION_POLL_MS);
  });

  /**
   * With only ended runs and no fresh decision, or before the first answer, the work is not read
   * again.
   */
  test("does not read again when nothing is open or waiting", () => {
    expect(agentWorkRefetchInterval(work({ runs: [run({ state: "FAILED" })] }), NOW)).toBe(false);
    expect(agentWorkRefetchInterval(undefined, NOW)).toBe(false);
  });
});

describe("agentRunsRefetchInterval", () => {
  const row = (state: AgentRunListResponse["state"]): AgentRunListResponse => ({
    id: `run-${state}`,
    kind: "BUILD",
    state,
    agentUserId: "agent-1",
    createdAt: "2026-12-01T11:00:00Z",
    waiting: false,
  });

  /**
   * The run list is read again every AGENT_WORK_POLL_MS while any run on the page is queued or
   * running.
   */
  test("reads the list again while a run on the page is queued or running", () => {
    expect(agentRunsRefetchInterval([row("SUCCEEDED"), row("QUEUED")])).toBe(AGENT_WORK_POLL_MS);
    expect(agentRunsRefetchInterval([row("RUNNING")])).toBe(AGENT_WORK_POLL_MS);
  });

  /**
   * The run list is not read again when every run on the page ended, when the page is empty, or
   * before the first answer.
   */
  test("stops once every run on the page ended, and before the first answer", () => {
    expect(agentRunsRefetchInterval([row("FAILED"), row("CANCELLED")])).toBe(false);
    expect(agentRunsRefetchInterval([])).toBe(false);
    expect(agentRunsRefetchInterval(undefined)).toBe(false);
  });
});
