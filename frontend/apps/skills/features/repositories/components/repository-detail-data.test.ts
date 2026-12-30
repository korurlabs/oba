import { describe, expect, test } from "bun:test";

import { repositoryListHrefs } from "./repository-detail-data";

describe("repositoryListHrefs", () => {
  /**
   * Each "All" link opens the full list filtered on the repository through the query value that
   * list reads, and the plans list shows every review state, not only the open plans.
   */
  test("filters each full list on the repository", () => {
    expect(repositoryListHrefs("repo-1")).toEqual({
      sessions: "/?repositoryId=repo-1",
      plans: "/plans?repositoryId=repo-1&reviewState=ALL",
      lessons: "/lessons?repositoryId=repo-1",
      releases: "/changes?view=releases&repository=repo-1",
      files: "/rules?scope=repository%3Arepo-1",
    });
  });

  test("encodes the id", () => {
    expect(repositoryListHrefs("a b").sessions).toBe("/?repositoryId=a%20b");
  });
});
