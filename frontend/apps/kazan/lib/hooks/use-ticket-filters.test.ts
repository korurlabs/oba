import { describe, expect, test } from "bun:test";
import { countActiveTicketFilters, type TicketFilterParams } from "./use-ticket-filters";

const noFilters = {
  search: null,
  statuses: null,
  types: null,
  priorities: null,
  drillTypes: null,
  assigneeIds: null,
  reviewerIds: null,
  createdByIds: null,
  labelIds: null,
  boardIds: null,
  projectId: null,
  dueDateStart: null,
  dueDateEnd: null,
  includeAllBoards: true,
  sortBy: "displayOrder",
  sortDirection: "asc",
} satisfies TicketFilterParams;

describe("countActiveTicketFilters", () => {
  test("counts chosen drill types once, however many are chosen", () => {
    expect(countActiveTicketFilters(noFilters)).toBe(0);
    expect(
      countActiveTicketFilters({
        ...noFilters,
        drillTypes: ["PROCEDURE_TEST", "CHAOS_EXPERIMENT"],
      })
    ).toBe(1);
    expect(countActiveTicketFilters({ ...noFilters, drillTypes: [] })).toBe(0);
  });
});
