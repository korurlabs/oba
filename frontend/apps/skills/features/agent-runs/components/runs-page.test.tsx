import { afterAll, beforeEach, describe, expect, mock, test } from "bun:test";
import { NextIntlClientProvider, createTranslator, type Messages } from "next-intl";
import type { ReactElement } from "react";
import { renderToStaticMarkup } from "react-dom/server";

import sharedMessages from "@oba/shared/locales/en";
import appMessages from "@/locales/en.json";
import { SkillsApiError } from "@/lib/api/errors";
import type { ApiResponse } from "@/types/api";

import type { AgentRunFilterParams } from "../hooks/use-agent-run-filter-params";
import type { AgentRunListResponse } from "../schemas";

// The run list, its URL filters and the platform's agents are stand-ins; the
// page, its rows and its words are real.
const NOW = Date.parse("2026-12-01T12:00:00Z");

let runsState: {
  data: ApiResponse<AgentRunListResponse[]> | undefined;
  error: Error | null;
  refetch: () => Promise<unknown>;
};
let filters: AgentRunFilterParams;

// Copies, not the namespaces: mock.module rewrites a loaded module in place, so the
// afterAll restore would otherwise put the mocks back for the files that run later.
const actualHooks = { ...(await import("../hooks/use-agent-runs")) };
const actualFilters = { ...(await import("../hooks/use-agent-run-filter-params")) };
const actualMachines = { ...(await import("@/features/machines/hooks/use-machines")) };
const actualProviders = { ...(await import("@oba/shared/providers")) };

mock.module("../hooks/use-agent-runs", () => ({
  ...actualHooks,
  useAgentRuns: () => runsState,
}));
mock.module("../hooks/use-agent-run-filter-params", () => ({
  ...actualFilters,
  useAgentRunFilterParams: () => [filters, () => Promise.resolve()],
}));
mock.module("@/features/machines/hooks/use-machines", () => ({
  ...actualMachines,
  useAgents: () => ({ data: undefined, error: null }),
}));
mock.module("@oba/shared/providers", () => ({
  ...actualProviders,
  useRuntimeConfig: () => ({ appUrls: { kazan: "https://kazan.test" } }),
}));

afterAll(() => {
  mock.module("../hooks/use-agent-runs", () => actualHooks);
  mock.module("../hooks/use-agent-run-filter-params", () => actualFilters);
  mock.module("@/features/machines/hooks/use-machines", () => actualMachines);
  mock.module("@oba/shared/providers", () => actualProviders);
});

const { RunRows, RunsPage } = await import("./runs-page");
const { agentOptions, runFilterCategories, toAgentRunQuery } = await import("./run-list-data");

const messages = { ...sharedMessages, ...appMessages };

/** A static render inside the app's real English messages, as its provider gives them. */
function markup(node: ReactElement): string {
  return renderToStaticMarkup(
    <NextIntlClientProvider locale="en" messages={messages} timeZone="UTC">
      {node}
    </NextIntlClientProvider>
  );
}

function row(overrides: Partial<AgentRunListResponse> = {}): AgentRunListResponse {
  return {
    id: "run-1",
    kind: "BUILD",
    state: "SUCCEEDED",
    agentUserId: "agent-1",
    agentName: "Builder Bot",
    ticketId: "ticket-1",
    ticketKey: "KAZ-7",
    boardId: "board-1",
    createdAt: new Date(NOW - 2 * 60 * 60 * 1000).toISOString(),
    startedAt: null,
    finishedAt: null,
    skillsSessionId: null,
    waiting: false,
    pullRequestUrl: null,
    ...overrides,
  };
}

function page(rows: AgentRunListResponse[]): ApiResponse<AgentRunListResponse[]> {
  return {
    success: true,
    data: rows,
    pagination: {
      totalElements: rows.length,
      totalPages: 1,
      currentPage: 1,
      pageSize: 25,
      first: true,
      last: true,
      empty: rows.length === 0,
    },
  };
}

beforeEach(() => {
  runsState = { data: undefined, error: null, refetch: () => Promise.resolve() };
  filters = { agentUserId: null, state: null, kind: null, page: 1 };
});

describe("RunRows", () => {
  /**
   * A row links to its ticket's runs page, the ticket in Kazan, its agent's runs, its Skills session
   * and its pull request, and shows the ticket key, the kind, the state, the waiting badge, when it
   * was queued and how long it has run.
   */
  test("links each run to its ticket's runs page, its session and its pull request", () => {
    const html = markup(
      <RunRows
        now={NOW}
        runs={[
          row({
            state: "RUNNING",
            kind: "PLAN",
            skillsSessionId: "session-1",
            waiting: true,
            startedAt: new Date(NOW - 60 * 60 * 1000).toISOString(),
            pullRequestUrl: "https://github.com/acme/api/pull/7",
          }),
        ]}
      />
    );
    expect(html).toContain('href="/runs/boards/board-1/tickets/ticket-1"');
    expect(html).toContain(">KAZ-7<");
    expect(html).toContain(">Plan<");
    expect(html).toContain(">Running<");
    expect(html).toContain("Waiting for input");
    expect(html).not.toContain("Waiting for you");
    expect(html).toContain('href="https://kazan.test/ticket/KAZ-7"');
    expect(html).toContain('href="/runs?agentUserId=agent-1"');
    expect(html).toContain(">Builder Bot<");
    expect(html).toContain('href="/sessions/session-1"');
    expect(html).toContain('href="https://github.com/acme/api/pull/7"');
    expect(html).toContain("api #7");
    expect(html).toContain("2 h ago");
    expect(html).toContain("Running for 1 h 00 min");
  });

  /**
   * A row whose ticket and agent are gone keeps the ticket key without a runs page link and names
   * the agent as unknown rather than by its id, and an http pull request URL gets no link.
   */
  test("keeps the key of a removed ticket and the id of a removed agent, without links", () => {
    const html = markup(
      <RunRows
        now={NOW}
        runs={[
          row({
            ticketId: null,
            boardId: null,
            agentName: null,
            agentUserId: "9f8e7d6c-0000-4000-8000-000000000003",
            pullRequestUrl: "http://github.com/acme/api/pull/7",
          }),
        ]}
      />
    );
    expect(html).toContain(">KAZ-7<");
    expect(html).not.toContain('href="/runs/');
    expect(html).toContain(">Unknown user<");
    expect(html).not.toContain(">Agent 9f8e7d6c<");
    expect(html).not.toContain("Waiting for input");
    // Only an https pull request link opens.
    expect(html).not.toContain("http://github.com");
  });

  /**
   * A duty run never had a ticket, so its row says "No ticket" instead of calling the ticket
   * removed, and links to none.
   */
  test("shows a duty run without a ticket, not as one whose ticket was removed", () => {
    const html = markup(
      <RunRows
        now={NOW}
        runs={[row({ kind: "DUTY", ticketId: null, ticketKey: null, boardId: null })]}
      />
    );
    expect(html).toContain(">Duty<");
    expect(html).toContain(">No ticket<");
    expect(html).not.toContain("Ticket removed");
    expect(html).not.toContain('href="/runs/');
    expect(html).not.toContain("https://kazan.test");
  });

  /**
   * A queued run says under its state why it has not started; an ended run, which the server sends
   * without a queue, says nothing of the kind.
   */
  test("shows why a queued run has not started, and nothing for an ended run", () => {
    const queued = markup(
      <RunRows
        now={NOW}
        runs={[
          row({
            state: "QUEUED",
            queue: {
              fireStatus: "RATE_LIMITED",
              fireCount: 1,
              waitingForTicketId: null,
              waitingForTicketKey: null,
            },
          }),
        ]}
      />
    );
    expect(queued).toContain("Rate-limited by the routine; fired again after a wait.");
    const ended = markup(<RunRows now={NOW} runs={[row({ queue: null })]} />);
    expect(ended).not.toMatch(/Held for|fire/i);
  });
});

describe("RunRows with the run's outcome", () => {
  /**
   * A row names its ticket by title next to the key, says under the state why the run failed (the
   * raw code on hover), and shows the pull request it opened by number with its state and CI
   * verdict, linked to GitHub.
   */
  test("names the ticket, says why the run failed and where its pull request stands", () => {
    const html = markup(
      <RunRows
        now={NOW}
        runs={[
          row({
            state: "FAILED",
            ticketTitle: "Show why an agent run failed",
            failureReason: "DEADLINE_PASSED",
            pullRequestUrl: "https://github.com/acme/api/pull/12",
            pullRequestNumber: 12,
            pullRequestState: "OPEN",
            pullRequestCiState: "RED",
          }),
        ]}
      />
    );
    expect(html).toContain('title="Show why an agent run failed"');
    expect(html).toContain(">Show why an agent run failed<");
    expect(html).toContain('title="DEADLINE_PASSED"');
    expect(html).toContain("The run did not finish before its deadline.");
    expect(html).toContain('href="https://github.com/acme/api/pull/12"');
    expect(html).toContain("api #12");
    expect(html).toContain(">Open<");
    expect(html).toContain(">CI failed<");
  });

  /** An agent's own reason code reads as words, as on the ticket's page. */
  test("reads an agent's own reason code as words", () => {
    const html = markup(
      <RunRows now={NOW} runs={[row({ state: "FAILED", failureReason: "VERIFICATION_FAILED" })]} />
    );
    expect(html).toContain("Verification failed.");
  });

  /**
   * A pull request URL that is not https gets no link, so the row shows only the number with the
   * state and CI verdict.
   */
  test("shows the pull request's number without a link when its URL is not https", () => {
    const html = markup(
      <RunRows
        now={NOW}
        runs={[
          row({
            pullRequestUrl: "http://github.com/acme/api/pull/12",
            pullRequestNumber: 12,
            pullRequestState: "MERGED",
            pullRequestCiState: "GREEN",
          }),
        ]}
      />
    );
    expect(html).not.toContain("http://github.com");
    expect(html).toContain(">#12<");
    expect(html).toContain(">Merged<");
    expect(html).toContain(">CI passed<");
  });

  /** A row the server sent without these fields shows nothing for them, never "null". */
  test("shows nothing for a title, reason or pull request the server left out", () => {
    const html = markup(<RunRows now={NOW} runs={[row({ state: "SUCCEEDED" })]} />);
    expect(html).not.toMatch(/null|undefined/);
    expect(html).not.toContain("CI ");
    expect(html).not.toContain(">#");
  });
});

describe("RunsPage", () => {
  /**
   * The page shows its loading state until the first answer, then the rows and the filter.
   */
  test("shows the loading state, then the rows", () => {
    expect(markup(<RunsPage />)).toContain("Loading the runs");
    runsState.data = page([row()]);
    const html = markup(<RunsPage />);
    expect(html).toContain(">KAZ-7<");
    expect(html).toContain("Filter");
  });

  /**
   * An empty list says there are no runs yet, and with a filter set it says no run matches.
   */
  test("says when there are no runs, and when the filters match none", () => {
    runsState.data = page([]);
    expect(markup(<RunsPage />)).toContain("No runs yet");
    filters = { ...filters, state: "FAILED" };
    expect(markup(<RunsPage />)).toContain("No run matches");
  });

  /**
   * A read refused with 403 GEN_SEC_003, a member who owns no agent, shows "cannot be shown" with
   * the words that name who may see runs.
   */
  test("tells a member who owns no agent that the runs cannot be shown", () => {
    runsState.error = new SkillsApiError("Forbidden", 403, "GEN_SEC_003");
    const html = markup(<RunsPage />);
    expect(html).toContain("The runs cannot be shown");
    expect(html).toContain("the agent&#x27;s owner");
  });

  /**
   * A failed reload keeps the rows already shown and says that the latest reload failed.
   */
  test("keeps the rows when a reload fails and says so", () => {
    runsState.data = page([row()]);
    runsState.error = new SkillsApiError("The server says no", 500, "GEN_INT_001");
    const html = markup(<RunsPage />);
    expect(html).toContain(">KAZ-7<");
    expect(html).toContain("The latest reload failed");
  });
});

describe("run list filters", () => {
  /**
   * The URL filters become a list request with only the filters that are set, and a page below 1
   * becomes page 1.
   */
  test("sends only the filters that are set, on a page of at least 1", () => {
    expect(toAgentRunQuery({ agentUserId: null, state: null, kind: null, page: 0 })).toEqual({
      page: 1,
      amount: 25,
    });
    expect(
      toAgentRunQuery({ agentUserId: "agent-1", state: "RUNNING", kind: "PLAN", page: 3 })
    ).toEqual({ page: 3, amount: 25, agentUserId: "agent-1", state: "RUNNING", kind: "PLAN" });
  });

  /**
   * Every kind the server sends, fix runs included, reads as words in the rows and in the Kind
   * filter, never as a message key.
   */
  test("names every run kind in the rows and offers each in the Kind filter", () => {
    const html = markup(
      <RunRows
        now={NOW}
        runs={[row({ id: "run-fix", kind: "FIX" }), row({ id: "run-ci", kind: "CI_FIX" })]}
      />
    );
    expect(html).toContain(">Fix review comments<");
    expect(html).toContain(">Fix failed checks<");
    expect(html).not.toContain("kind.");

    const runMessages: Messages = appMessages;
    const t = createTranslator({ locale: "en", messages: runMessages, namespace: "agentRuns" });
    const kind = runFilterCategories(t, filters, () => {}, [], null).find(
      (category) => category.key === "kind"
    );
    expect(kind?.options).toEqual([
      { value: "PLAN", label: "Plan" },
      { value: "BUILD", label: "Build" },
      { value: "FIX", label: "Fix review comments" },
      { value: "CI_FIX", label: "Fix failed checks" },
      { value: "DUTY", label: "Duty" },
    ]);
  });

  /**
   * A succeeded plan run reads as a submitted plan and a succeeded build run as an opened pull
   * request, so neither reads as a finished ticket; a run shows how long it took, and a queued run
   * that it has not started.
   */
  test("names what a succeeded run produced and how long each run took", () => {
    const at = (minutes: number) => new Date(NOW - minutes * 60 * 1000).toISOString();
    const html = markup(
      <RunRows
        now={NOW}
        runs={[
          row({ id: "run-plan", kind: "PLAN", startedAt: at(30), finishedAt: at(27) }),
          row({ id: "run-build", kind: "BUILD", startedAt: at(20), finishedAt: at(19.5) }),
          row({ id: "run-fix", kind: "FIX", state: "QUEUED" }),
        ]}
      />
    );
    expect(html).toContain(">Plan submitted<");
    expect(html).toContain(">Pull request opened<");
    expect(html).not.toContain(">Succeeded<");
    expect(html).toContain("3 min 00 s");
    expect(html).toContain("30 s");
    expect(html).toContain(">Not started<");
  });

  /**
   * The agent filter merges the organization's agents with the agents of the rows, once each,
   * sorted by name.
   */
  test("offers the organization's agents and the agents of the rows, once each, by name", () => {
    const runMessages: Messages = appMessages;
    const t = createTranslator({ locale: "en", messages: runMessages, namespace: "agentRuns" });
    const options = agentOptions(
      t,
      [{ id: "agent-2", name: "Zulu Bot" }],
      [row(), row({ id: "run-2", agentUserId: "agent-2", agentName: "Zulu Bot" })]
    );
    // The organization's agent arrives first but sorts last, so the order proves the sort.
    expect(options).toEqual([
      { value: "agent-1", label: "Builder Bot" },
      { value: "agent-2", label: "Zulu Bot" },
    ]);
  });
});
