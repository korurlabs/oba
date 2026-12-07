import { describe, expect, test } from "bun:test";

import { ORGANIZATION_WIDE, type LessonFilterParams } from "../hooks/use-lesson-filter-params";
import { lessonFilterCategories } from "./lesson-filters";

const DEFAULTS: LessonFilterParams = {
  search: null,
  status: null,
  repositoryId: null,
  userId: null,
  page: 1,
};
const OPTIONS = {
  repositories: [{ id: "r1", name: "oba" }],
  users: [],
} as unknown as Parameters<typeof lessonFilterCategories>[2];

describe("the lesson list's filter categories", () => {
  test("Status comes first and offers To approve for the proposed lessons", () => {
    const changes: unknown[] = [];
    const [status] = lessonFilterCategories(DEFAULTS, (change) => changes.push(change), OPTIONS);
    expect(status?.key).toBe("status");
    expect(status?.options).toEqual([
      { value: "PROPOSED", label: "To approve" },
      { value: "APPROVED", label: "Approved" },
      { value: "REJECTED", label: "Rejected" },
      { value: "RETIRED", label: "Retired" },
    ]);
    if (status?.mode !== "single") throw new Error("Status is a single choice");
    status.onChange("PROPOSED");
    status.onChange(null);
    expect(changes).toEqual([{ status: "PROPOSED" }, { status: null }]);
  });

  test("Repository offers Organization-wide first and keeps a chosen value it no longer lists", () => {
    const repository = lessonFilterCategories(
      { ...DEFAULTS, repositoryId: "gone" },
      () => {},
      OPTIONS
    ).find((category) => category.key === "repositoryId");
    expect(repository?.options.map((option) => option.value)).toEqual([
      ORGANIZATION_WIDE,
      "r1",
      "gone",
    ]);
  });
});
