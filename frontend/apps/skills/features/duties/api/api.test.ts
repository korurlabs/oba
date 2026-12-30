import { afterAll, beforeEach, describe, expect, mock, test } from "bun:test";

const calls: unknown[][] = [];
// A copy, not the namespace: mock.module rewrites a loaded module in place, so the
// afterAll restore would otherwise put the mock back for the files that run later.
const actualClient = { ...(await import("@/lib/api/client")) };

const record =
  (method: string) =>
  async (...args: unknown[]) => {
    calls.push([method, ...args]);
    return { data: { success: true, data: null } };
  };

mock.module("@/lib/api/client", () => ({
  api: { get: record("GET"), post: record("POST"), put: record("PUT") },
}));

afterAll(() => {
  mock.module("@/lib/api/client", () => actualClient);
});

const duties = await import(".");

beforeEach(() => {
  calls.length = 0;
});

describe("duty calls", () => {
  test("the list sends its page as query params and the detail reads by encoded id", async () => {
    await duties.listDuties({ page: 2, amount: 25 });
    await duties.getDuty("a/b");
    expect(calls).toEqual([
      ["GET", "/skills/duties", { params: { page: 2, amount: 25 } }],
      ["GET", "/skills/duties/a%2Fb"],
    ]);
  });

  test("the journal sends its page as query params and reads by encoded id", async () => {
    await duties.listDutyJournal("a/b", { page: 2, amount: 25 });
    expect(calls).toEqual([
      ["GET", "/skills/duties/a%2Fb/journal", { params: { page: 2, amount: 25 } }],
    ]);
  });

  test("a create posts the body and an update puts it with the version", async () => {
    const data = {
      name: "Sample duty",
      goal: "Sample goal",
      workflowName: "sample-workflow",
      maxRunsPerDay: 1,
      maxTicketStartsPerWeek: 0,
      agentUserId: "u-1",
      namedUserId: "u-2",
      repositoryId: "r-1",
      startTime: "06:30",
    };
    await duties.createDuty(data);
    await duties.updateDuty("a/b", { ...data, version: 3 });
    expect(calls).toEqual([
      ["POST", "/skills/duties", data],
      ["PUT", "/skills/duties/a%2Fb", { ...data, version: 3 }],
    ]);
  });

  test("start sends only the version and stop sends no body", async () => {
    await duties.startDuty("a/b", { version: 3 });
    await duties.stopDuty("a/b");
    expect(calls).toEqual([
      ["POST", "/skills/duties/a%2Fb/start", { version: 3 }],
      ["POST", "/skills/duties/a%2Fb/stop"],
    ]);
  });
});
