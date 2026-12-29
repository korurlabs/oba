import { describe, expect, test } from "bun:test";

import {
  DutyStatusSchema,
  dutyDetailResponseSchema,
  dutyListResponseSchema,
  dutyQueryRequestSchema,
  dutyStartRequestSchema,
  type DutyListResponse,
} from ".";

const ROW: DutyListResponse = {
  id: "d-1",
  name: "Sample duty",
  status: "STOPPED",
  agent: { id: "u-1", name: "Sample agent" },
  namedUser: { id: "u-2", name: null },
  repository: { id: "r-1", name: "village" },
  workflowName: "sample-workflow",
  maxRunsPerDay: 1,
  maxTicketStartsPerWeek: 0,
  startTime: "06:30",
};

describe("duty schemas", () => {
  test("the status is ACTIVE, PAUSED or STOPPED and nothing else", () => {
    expect(DutyStatusSchema.options).toEqual(["ACTIVE", "PAUSED", "STOPPED"]);
    expect(DutyStatusSchema.safeParse("RUNNING").success).toBe(false);
  });

  test("a row takes a reference without a name; the detail adds goal and version", () => {
    const detail = { ...ROW, goal: "Sample goal", version: 3 };
    expect(dutyListResponseSchema.parse(ROW)).toEqual(ROW);
    expect(dutyDetailResponseSchema.parse(detail)).toEqual(detail);
    expect(dutyDetailResponseSchema.safeParse(ROW).success).toBe(false);
  });

  test.each([
    [{}, true],
    [{ page: 1, amount: 50 }, true],
    [{ page: 0 }, false],
    [{ amount: 51 }, false],
  ])("the query %j is accepted: %p", (query, accepted) => {
    expect(dutyQueryRequestSchema.safeParse(query).success).toBe(accepted);
  });

  test("a start needs the version", () => {
    expect(dutyStartRequestSchema.parse({ version: 0 })).toEqual({ version: 0 });
    expect(dutyStartRequestSchema.safeParse({}).success).toBe(false);
  });
});
