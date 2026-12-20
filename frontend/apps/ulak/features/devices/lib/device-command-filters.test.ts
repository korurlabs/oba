import { describe, expect, test } from "bun:test";
import { toDeviceCommandQuery } from "./device-command-filters";

describe("toDeviceCommandQuery", () => {
  test("sends the page, the page size and the sort", () => {
    expect(toDeviceCommandQuery({ page: 2, sortBy: "status", sortDirection: "asc" })).toEqual({
      page: 2,
      amount: 20,
      sortBy: "status",
      sortDirection: "asc",
    });
  });

  test("never sends a page below 1", () => {
    expect(toDeviceCommandQuery({ page: 0, sortBy: "createdAt", sortDirection: "desc" }).page).toBe(
      1
    );
  });
});
