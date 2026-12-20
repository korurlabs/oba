import { describe, expect, test } from "bun:test";
import { createTranslator, type Messages } from "next-intl";

import en from "@/locales/en.json";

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
} as unknown as Parameters<typeof lessonFilterCategories>[3];
// The real English messages, so the labels are checked as a reader sees them.
const messages: Messages = en;
const t = createTranslator({ locale: "en", messages, namespace: "lessons" });

describe("the lesson list's filter categories", () => {
  /** The status filter comes first, calls proposed lessons Awaiting approval and reports each choice. */
  test("Status comes first and offers Awaiting approval for the proposed lessons", () => {
    const changes: unknown[] = [];
    const [status] = lessonFilterCategories(t, DEFAULTS, (change) => changes.push(change), OPTIONS);
    expect(status?.key).toBe("status");
    expect(status?.options).toEqual([
      { value: "PROPOSED", label: "Awaiting approval" },
      { value: "APPROVED", label: "Approved" },
      { value: "REJECTED", label: "Rejected" },
      { value: "RETIRED", label: "Retired" },
    ]);
    if (status?.mode !== "single") throw new Error("Status is a single choice");
    status.onChange("PROPOSED");
    status.onChange(null);
    expect(changes).toEqual([{ status: "PROPOSED" }, { status: null }]);
  });

  /** Repository offers Organization-wide first and keeps a chosen value it no longer lists. */
  test("Repository offers Organization-wide first and keeps a chosen value it no longer lists", () => {
    const repository = lessonFilterCategories(
      t,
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
