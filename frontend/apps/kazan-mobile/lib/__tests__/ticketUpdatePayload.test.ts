import { describe, expect, it } from "bun:test";

import type { TicketDetail } from "@/lib/schemas/tickets";
import {
  isStatusOnlyChange,
  toTicketUpdateRequest,
  type TicketUpdateRequest,
} from "@/lib/ticketUpdatePayload";

/** A DRILL ticket with every field a full update sends back set. */
const DETAIL: TicketDetail = {
  id: "t-1",
  createdAt: "2026-12-01T08:00:00Z",
  updatedAt: "2026-12-02T08:00:00Z",
  title: "Restore the backup",
  description: "Restore last night's backup to staging.",
  key: "KZN-7",
  type: "DRILL",
  status: "IN_PROGRESS",
  priority: "HIGH",
  missionRank: "L",
  dueDate: "2026-12-31T17:00:00Z",
  rca: null,
  lessonsLearned: null,
  assignees: [{ id: "a-row", userId: "u-1", email: null, firstName: null, lastName: null }],
  reviewers: [{ id: "r-row", userId: "u-2", email: null, firstName: null, lastName: null }],
  project: { id: "p-1", name: "Platform" },
  milestone: { id: "m-1", name: "Q4" },
  board: { id: "b-1", name: "Kazan", slug: "kazan" },
  parentTicketId: "t-0",
  labels: [
    { id: "l-1", name: "ops" },
    { id: "l-2", name: "backup" },
  ],
  sprint: { id: "s-1", name: "Sprint 14" },
  backlog: null,
  percentage: 40,
  weight: 3,
  playbookId: null,
  control: { id: "c-1" },
  vulnerability: { id: "v-1" },
  drill: {
    type: "PROCEDURE_TEST",
    runbookId: "rb-1",
    playbookId: null,
    intervalMonths: 6,
    hypothesis: null,
    scope: null,
    allowedFaults: null,
    abortConditions: null,
    rollback: null,
    scenario: "Server deleted",
    successCriteria: "All rows are back",
    outcome: "FAILED",
  },
  version: 7,
};

const UNCHANGED: TicketUpdateRequest = {
  title: "Restore the backup",
  description: "Restore last night's backup to staging.",
  type: "DRILL",
  status: "IN_PROGRESS",
  priority: "HIGH",
  projectId: "p-1",
  milestoneId: "m-1",
  controlId: "c-1",
  vulnerabilityId: "v-1",
  playbookId: null,
  parentTicketId: "t-0",
  percentage: 40,
  weight: 3,
  missionRank: "L",
  rca: null,
  lessonsLearned: null,
  dueDate: "2026-12-31T17:00:00Z",
  assigneeIds: ["u-1"],
  reviewerIds: ["u-2"],
  labelIds: ["l-1", "l-2"],
  drill: {
    type: "PROCEDURE_TEST",
    runbookId: "rb-1",
    playbookId: null,
    intervalMonths: 6,
    hypothesis: null,
    scope: null,
    allowedFaults: null,
    abortConditions: null,
    rollback: null,
    scenario: "Server deleted",
    successCriteria: "All rows are back",
    outcome: "FAILED",
  },
  version: 7,
};

describe("toTicketUpdateRequest", () => {
  it("copies every field of the detail, with the user ids of people and the version read", () => {
    expect(toTicketUpdateRequest(DETAIL, {})).toEqual(UNCHANGED);
  });

  it("lays the changed fields over the detail and keeps the rest", () => {
    expect(toTicketUpdateRequest(DETAIL, { priority: "LOW", assigneeIds: ["u-1", "u-3"] })).toEqual(
      { ...UNCHANGED, priority: "LOW", assigneeIds: ["u-1", "u-3"] }
    );
  });

  it("sends null and an empty list as given, which clear the field", () => {
    const request: TicketUpdateRequest = toTicketUpdateRequest(DETAIL, {
      milestoneId: null,
      dueDate: null,
      labelIds: [],
    });
    expect(request.milestoneId).toBeNull();
    expect(request.dueDate).toBeNull();
    expect(request.labelIds).toEqual([]);
    expect(request.projectId).toBe("p-1");
  });

  it("keeps the value read for a key left undefined", () => {
    expect(toTicketUpdateRequest(DETAIL, { priority: undefined }).priority).toBe("HIGH");
  });

  it("sends a blank description, root cause analysis or lessons learned as null", () => {
    const request: TicketUpdateRequest = toTicketUpdateRequest(DETAIL, {
      description: "  ",
      rca: "",
      lessonsLearned: "\n",
    });
    expect(request.description).toBeNull();
    expect(request.rca).toBeNull();
    expect(request.lessonsLearned).toBeNull();
  });

  it("fills the fields a detail leaves out with null and empty lists", () => {
    const sparse: TicketDetail = {
      id: "t-2",
      createdAt: "2026-12-01T08:00:00Z",
      updatedAt: "2026-12-01T08:00:00Z",
      title: "Fix login",
      key: "KZN-8",
      type: "BUG",
      status: "TODO",
      priority: "MEDIUM",
      missionRank: "S",
      dueDate: null,
      board: { id: "b-1", name: "Kazan", slug: "kazan" },
      percentage: 0,
      version: 0,
    };
    expect(toTicketUpdateRequest(sparse, {})).toEqual({
      title: "Fix login",
      description: null,
      type: "BUG",
      status: "TODO",
      priority: "MEDIUM",
      projectId: null,
      milestoneId: null,
      controlId: null,
      vulnerabilityId: null,
      playbookId: null,
      parentTicketId: null,
      percentage: 0,
      weight: null,
      missionRank: "S",
      rca: null,
      lessonsLearned: null,
      dueDate: null,
      assigneeIds: [],
      reviewerIds: [],
      labelIds: [],
      drill: null,
      version: 0,
    });
  });
});

describe("isStatusOnlyChange", () => {
  it("is true for a status alone", () => {
    expect(isStatusOnlyChange({ status: "DONE" })).toBe(true);
    expect(isStatusOnlyChange({ status: "DONE", priority: undefined })).toBe(true);
  });

  it("is false when another field changes with it, such as an incident's texts", () => {
    expect(isStatusOnlyChange({ status: "DONE", rca: "Cause", lessonsLearned: "Lesson" })).toBe(
      false
    );
    expect(isStatusOnlyChange({ priority: "LOW" })).toBe(false);
    expect(isStatusOnlyChange({})).toBe(false);
  });
});
