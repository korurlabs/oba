import { describe, expect, test } from "bun:test";

import {
  ticketUpdateRequestSchema,
  type TicketDetailResponse,
  type TicketUpdateRequest,
} from "../schemas";
import { toTicketUpdateRequest } from "./ticket-update-payload";

/** A detail with every field the update sends back set to a value. */
function fullDetail(): TicketDetailResponse {
  return {
    id: "ticket-1",
    createdAt: "2026-12-01T10:00:00Z",
    updatedAt: "2026-12-02T10:00:00Z",
    title: "Restore the backup",
    description: "<p>Restore last night's backup.</p>",
    key: "OPS-7",
    displayOrder: 3,
    type: "DRILL",
    status: "IN_PROGRESS",
    priority: "HIGH",
    missionRank: "L",
    percentage: 40,
    weight: 5,
    dueDate: "2026-12-31T17:00:00Z",
    rca: "An expired certificate.",
    lessonsLearned: "Track certificate expiry.",
    assignees: [
      {
        id: "assignment-1",
        userId: "user-1",
        email: "a@example.com",
        firstName: "Ada",
        lastName: "Lovelace",
      } as NonNullable<TicketDetailResponse["assignees"]>[number],
    ],
    reviewers: [
      { id: "review-1", userId: "user-2", email: "b@example.com", firstName: "Bob", lastName: "Lee" },
    ],
    project: { id: "project-1" } as TicketDetailResponse["project"],
    milestone: {
      id: "milestone-1",
      name: "Q4",
      status: "OPEN",
      targetDate: "2026-12-31",
      boardId: "board-1",
    } as TicketDetailResponse["milestone"],
    control: { id: "control-1", key: "KCTL-01", name: "Backups", outcome: "PASS" },
    vulnerability: {
      id: "vulnerability-1",
      key: "KVE-07",
      title: "Old OpenSSL",
      severity: "CRITICAL",
      status: "OPEN",
    },
    parentTicketId: "parent-1",
    labels: [{ id: "label-1" } as NonNullable<TicketDetailResponse["labels"]>[number]],
    drill: {
      type: "PROCEDURE_TEST",
      runbookId: "runbook-1",
      runbookKey: "KRB-01",
      runbookTitle: "Restore",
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
      nextTicketId: "ticket-2",
    },
    playbookId: "playbook-1",
    playbookKey: "KPBK-02",
    playbookTitle: "Ransomware",
    hasAgentRuns: false,
    version: 7,
  };
}

const EXPECTED_FROM_DETAIL: TicketUpdateRequest = {
  title: "Restore the backup",
  description: "<p>Restore last night's backup.</p>",
  type: "DRILL",
  status: "IN_PROGRESS",
  priority: "HIGH",
  projectId: "project-1",
  milestoneId: "milestone-1",
  controlId: "control-1",
  vulnerabilityId: "vulnerability-1",
  playbookId: "playbook-1",
  parentTicketId: "parent-1",
  percentage: 40,
  weight: 5,
  missionRank: "L",
  rca: "An expired certificate.",
  lessonsLearned: "Track certificate expiry.",
  dueDate: "2026-12-31T17:00:00Z",
  assigneeIds: ["user-1"],
  reviewerIds: ["user-2"],
  labelIds: ["label-1"],
  drill: {
    type: "PROCEDURE_TEST",
    runbookId: "runbook-1",
    playbookId: undefined,
    intervalMonths: 6,
    hypothesis: undefined,
    scope: undefined,
    allowedFaults: undefined,
    abortConditions: undefined,
    rollback: undefined,
    scenario: "Server deleted",
    successCriteria: "All rows are back",
    outcome: "FAILED",
  },
  expiration: null,
  version: 7,
};

describe("toTicketUpdateRequest", () => {
  test("sends every field back as the detail holds it, with its version", () => {
    const request = toTicketUpdateRequest(fullDetail());

    expect(request).toEqual(EXPECTED_FROM_DETAIL);
    expect(ticketUpdateRequestSchema.safeParse(request).success).toBe(true);
  });

  test("sends people by user id, not by assignment id", () => {
    const request = toTicketUpdateRequest(fullDetail());

    expect(request.assigneeIds).toEqual(["user-1"]);
    expect(request.reviewerIds).toEqual(["user-2"]);
  });

  test("lays the changes over the detail and keeps every other field", () => {
    const request = toTicketUpdateRequest(fullDetail(), {
      title: "Restore the weekly backup",
      status: "DONE",
      assigneeIds: [],
    });

    expect(request).toEqual({
      ...EXPECTED_FROM_DETAIL,
      title: "Restore the weekly backup",
      status: "DONE",
      assigneeIds: [],
    });
  });

  test("a null change clears the field", () => {
    const request = toTicketUpdateRequest(fullDetail(), {
      milestoneId: null,
      parentTicketId: null,
      weight: null,
      dueDate: null,
    });

    expect(request.milestoneId).toBeNull();
    expect(request.parentTicketId).toBeNull();
    expect(request.weight).toBeNull();
    expect(request.dueDate).toBeNull();
    expect(request.controlId).toBe("control-1");
  });

  test("an undefined change keeps the detail's value", () => {
    const request = toTicketUpdateRequest(fullDetail(), { status: undefined, rca: undefined });

    expect(request.status).toBe("IN_PROGRESS");
    expect(request.rca).toBe("An expired certificate.");
  });

  test("the version cannot be lost by a change that leaves it out", () => {
    expect(toTicketUpdateRequest(fullDetail(), { title: "New" }).version).toBe(7);
  });

  test("a blank text is sent as null, which the server takes as removing it", () => {
    const request = toTicketUpdateRequest(fullDetail(), {
      description: "",
      rca: "   ",
      lessonsLearned: "",
    });

    expect(request.description).toBeNull();
    expect(request.rca).toBeNull();
    expect(request.lessonsLearned).toBeNull();
  });

  test("a sparse detail sends nulls and empty lists, never undefined", () => {
    const sparse: TicketDetailResponse = {
      id: "ticket-3",
      createdAt: "2026-12-01T10:00:00Z",
      updatedAt: "2026-12-01T10:00:00Z",
      title: "Fix the login",
      key: "WEB-3",
      displayOrder: 0,
      type: "BUG",
      status: "TODO",
      priority: "MEDIUM",
      percentage: 0,
      hasAgentRuns: false,
      version: 0,
    };

    expect(toTicketUpdateRequest(sparse)).toEqual({
      title: "Fix the login",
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
      missionRank: "M",
      rca: null,
      lessonsLearned: null,
      dueDate: null,
      assigneeIds: [],
      reviewerIds: [],
      labelIds: [],
      drill: null,
      expiration: null,
      version: 0,
    });
  });
});
