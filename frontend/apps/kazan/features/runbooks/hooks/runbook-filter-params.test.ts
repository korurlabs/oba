import { describe, expect, test } from "bun:test";
import { loadRunbookFilterParams, toRunbookListParams } from "./runbook-filter-params";

describe("loadRunbookFilterParams", () => {
  test("defaults to the key order, oldest first, without search", () => {
    expect(toRunbookListParams(loadRunbookFilterParams({}))).toEqual({
      sortBy: "key",
      sortDirection: "asc",
    });
  });

  test("reads search, key and sort from the URL", () => {
    const filters = loadRunbookFilterParams({
      search: "restore",
      key: " KRBK-03 ",
      sortBy: "updatedAt",
      sortDirection: "desc",
    });
    expect(toRunbookListParams(filters)).toEqual({
      sortBy: "updatedAt",
      sortDirection: "desc",
      search: "restore",
      key: "KRBK-03",
    });
  });

  test("falls back to the key order for a column the server does not sort by", () => {
    expect(toRunbookListParams(loadRunbookFilterParams({ sortBy: "stepCount" })).sortBy).toBe(
      "key"
    );
  });

  test("leaves an empty search and key out", () => {
    expect(toRunbookListParams(loadRunbookFilterParams({ search: "", key: "  " }))).toEqual({
      sortBy: "key",
      sortDirection: "asc",
    });
  });
});
