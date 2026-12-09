import { describe, expect, test } from "bun:test";
import { DRILLS_PATH, drillsHrefWithQuery } from "./drill-routes";

describe("drillsHrefWithQuery", () => {
  test("sends a bare old link to the register", () => {
    expect(drillsHrefWithQuery({})).toBe(DRILLS_PATH);
  });

  test("keeps every filter of the old link, repeated values included", () => {
    expect(
      drillsHrefWithQuery({ search: "restore", statuses: ["TODO", "DONE"], gone: undefined })
    ).toBe("/drills?search=restore&statuses=TODO&statuses=DONE");
  });
});
