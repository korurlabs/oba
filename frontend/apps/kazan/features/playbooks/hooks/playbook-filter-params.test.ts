import { describe, expect, test } from "bun:test";
import { loadPlaybookFilterParams, toPlaybookListParams } from "./playbook-filter-params";

describe("loadPlaybookFilterParams", () => {
  test("defaults to the key order, oldest first, without search", () => {
    expect(toPlaybookListParams(loadPlaybookFilterParams({}))).toEqual({
      sortBy: "key",
      sortDirection: "asc",
    });
  });

  test("reads search, key and sort from the URL", () => {
    const filters = loadPlaybookFilterParams({
      search: "ransomware",
      key: " KPBK-02 ",
      sortBy: "updatedAt",
      sortDirection: "desc",
    });
    expect(toPlaybookListParams(filters)).toEqual({
      sortBy: "updatedAt",
      sortDirection: "desc",
      search: "ransomware",
      key: "KPBK-02",
    });
  });

  test("falls back to the key order for a column the server does not sort by", () => {
    expect(
      toPlaybookListParams(loadPlaybookFilterParams({ sortBy: "runbookCount" })).sortBy
    ).toBe("key");
  });

  test("leaves an empty search and key out", () => {
    expect(toPlaybookListParams(loadPlaybookFilterParams({ search: "", key: "  " }))).toEqual({
      sortBy: "key",
      sortDirection: "asc",
    });
  });
});
