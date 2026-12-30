import { describe, expect, test } from "bun:test";

import {
  agentPullRequestResponseSchema,
  agentRunListResponseSchema,
  agentRunResponseSchema,
  agentWorkResponseSchema,
} from ".";

const LIST_ROW = {
  id: "run-1",
  kind: "BUILD",
  state: "FAILED",
  agentUserId: "agent-1",
  agentName: "Builder Bot",
  ticketId: "ticket-1",
  ticketKey: "KZN-311",
  boardId: "board-1",
  createdAt: "2026-12-20T09:00:00Z",
  waiting: false,
};

const RUN = {
  id: "run-1",
  ticketId: "ticket-1",
  agentUserId: "agent-1",
  kind: "BUILD",
  state: "FAILED",
  waiting: false,
  workflowPath: null,
  releaseNumber: null,
  createdAt: "2026-12-20T09:00:00Z",
};

const PULL_REQUEST = {
  repositoryFullName: "acme/api",
  number: 12,
  url: "https://github.com/acme/api/pull/12",
  headBranch: "agent/kzn-311",
  state: "OPEN",
  ciState: "PENDING",
  fixRunsUsed: 0,
  maxFixRuns: 10,
};

const WORK = {
  runs: [],
  plans: [],
  startableAgents: [],
  ticketKey: "KZN-311",
};

describe("run list row", () => {
  test("carries the failure reason, the ticket title and the pull request", () => {
    const row = agentRunListResponseSchema.parse({
      ...LIST_ROW,
      failureReason: "VERIFICATION_FAILED",
      ticketTitle: "Show why an agent run failed",
      pullRequestUrl: "https://github.com/acme/api/pull/12",
      pullRequestNumber: 12,
      pullRequestState: "OPEN",
      pullRequestCiState: "GREEN",
    });
    expect(row.failureReason).toBe("VERIFICATION_FAILED");
    expect(row.ticketTitle).toBe("Show why an agent run failed");
    expect(row.pullRequestNumber).toBe(12);
    expect(row.pullRequestState).toBe("OPEN");
    expect(row.pullRequestCiState).toBe("GREEN");
  });

  /** The server leaves nulls out of the JSON, so a row without the new fields parses too. */
  test("parses without the new fields, and with them null", () => {
    const row = agentRunListResponseSchema.parse(LIST_ROW);
    expect(row.failureReason).toBeUndefined();
    expect(row.pullRequestNumber).toBeUndefined();
    const nulls = agentRunListResponseSchema.parse({
      ...LIST_ROW,
      failureReason: null,
      ticketTitle: null,
      pullRequestNumber: null,
      pullRequestState: null,
      pullRequestCiState: null,
    });
    expect(nulls.pullRequestState).toBeNull();
  });

  test("refuses a pull request state or CI verdict it does not know", () => {
    expect(
      agentRunListResponseSchema.safeParse({ ...LIST_ROW, pullRequestState: "DRAFT" }).success
    ).toBe(false);
    expect(
      agentRunListResponseSchema.safeParse({ ...LIST_ROW, pullRequestCiState: "YELLOW" }).success
    ).toBe(false);
  });
});

describe("ticket agent work", () => {
  test("a run carries its failure detail, or none", () => {
    expect(
      agentRunResponseSchema.parse({ ...RUN, failureDetail: "mvn clean verify failed" })
        .failureDetail
    ).toBe("mvn clean verify failed");
    expect(agentRunResponseSchema.parse(RUN).failureDetail).toBeUndefined();
  });

  test("a duty run parses with a null ticket id", () => {
    const run = agentRunResponseSchema.parse({ ...RUN, kind: "DUTY", ticketId: null });
    expect(run.kind).toBe("DUTY");
    expect(run.ticketId).toBeNull();
  });

  test("a pull request carries the head of the last conflict report, or none", () => {
    expect(
      agentPullRequestResponseSchema.parse({
        ...PULL_REQUEST,
        conflictHeadSha: "89abcdef0123456789abcdef0123456789abcdef",
      }).conflictHeadSha
    ).toBe("89abcdef0123456789abcdef0123456789abcdef");
    expect(agentPullRequestResponseSchema.parse(PULL_REQUEST).conflictHeadSha).toBeUndefined();
  });

  test("names the ticket by its title and status, and parses without them", () => {
    const work = agentWorkResponseSchema.parse({
      ...WORK,
      ticketTitle: "Show why an agent run failed",
      ticketStatus: "WAITING_FOR_THIRD_PARTY",
    });
    expect(work.ticketTitle).toBe("Show why an agent run failed");
    expect(work.ticketStatus).toBe("WAITING_FOR_THIRD_PARTY");
    expect(agentWorkResponseSchema.parse(WORK).ticketStatus).toBeUndefined();
  });

  test("refuses a ticket status Kazan does not have", () => {
    expect(agentWorkResponseSchema.safeParse({ ...WORK, ticketStatus: "CLOSED" }).success).toBe(
      false
    );
  });
});
