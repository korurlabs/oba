import { describe, expect, test } from "bun:test";
import { hasActiveDeviceFilter, toDeviceQuery, type DeviceFilterParams } from "./device-filters";

const defaults: DeviceFilterParams = {
  search: null,
  status: null,
  owner: null,
  page: 1,
  sortBy: "serialNumber",
  sortDirection: "asc",
};

describe("toDeviceQuery", () => {
  test("sends the page, the page size and the sort, and leaves out empty filters", () => {
    expect(toDeviceQuery(defaults)).toEqual({
      page: 1,
      amount: 25,
      sortBy: "serialNumber",
      sortDirection: "asc",
    });
  });

  test("sends the trimmed search, the status and the owner as ownerUserId", () => {
    const query = toDeviceQuery({
      ...defaults,
      search: "  C02X ",
      status: "ENROLLED",
      owner: "user-1",
      page: 3,
      sortBy: "lastCheckInAt",
      sortDirection: "desc",
    });

    expect(query).toEqual({
      page: 3,
      amount: 25,
      sortBy: "lastCheckInAt",
      sortDirection: "desc",
      search: "C02X",
      status: "ENROLLED",
      ownerUserId: "user-1",
    });
  });

  test("cuts a search to the API's limit and never sends a page below 1", () => {
    const query = toDeviceQuery({ ...defaults, search: "x".repeat(150), page: 0 });

    expect(query.search).toHaveLength(100);
    expect(query.page).toBe(1);
  });
});

describe("hasActiveDeviceFilter", () => {
  test("is true only when the search or a filter narrows the list", () => {
    expect(hasActiveDeviceFilter(defaults)).toBe(false);
    expect(hasActiveDeviceFilter({ ...defaults, search: "  " })).toBe(false);
    expect(hasActiveDeviceFilter({ ...defaults, search: "mac" })).toBe(true);
    expect(hasActiveDeviceFilter({ ...defaults, status: "PENDING" })).toBe(true);
    expect(hasActiveDeviceFilter({ ...defaults, owner: "user-1" })).toBe(true);
  });
});
