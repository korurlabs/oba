import { describe, expect, test } from "bun:test";
import { categoryActiveCount, nextSingleValue } from "@oba/ui/sky/filter-popover";
import { createTranslator, type Messages } from "next-intl";

import en from "@/locales/en.json";

import type { PlanFilterParams } from "../hooks/use-plan-filter-params";
import { DEFAULT_REVIEW_STATE, NO_PLAN_FILTERS, planFilterCategories } from "./plan-filters";

const DEFAULTS: PlanFilterParams = {
  search: null,
  repositoryId: null,
  packId: null,
  kind: null,
  reviewState: "OPEN",
  userId: null,
  page: 1,
};

// The real English messages, so each option reads as on screen.
const messages: Messages = en;
const t = createTranslator({ locale: "en", messages, namespace: "plans" });

function review(filters: PlanFilterParams, changes: Partial<PlanFilterParams>[]) {
  const category = planFilterCategories(t, filters, (change) => changes.push(change), undefined)[0];
  if (category?.mode !== "single") throw new Error("review is a single select");
  return category;
}

describe("the plan list's Review filter", () => {
  /** The Review filter starts on Open, which counts as no active filter, and offers Waiting for review, Changes requested, Approved, Not reviewed and All in that order. */
  test("defaults to Open, which counts as no filter", () => {
    const category = review(DEFAULTS, []);
    expect(category.key).toBe("reviewState");
    expect(category.defaultValue).toBe("OPEN");
    expect(categoryActiveCount(category)).toBe(0);
    expect(categoryActiveCount(review({ ...DEFAULTS, reviewState: "ALL" }, []))).toBe(1);
    expect(category.options.map((option) => option.label)).toEqual([
      "Waiting for review",
      "Changes requested",
      "Approved",
      "Not reviewed",
      "All",
    ]);
  });

  /** Choosing Closed in the Review filter asks for the closed plans only. */
  test("Closed asks for the plans no one decided before their session ended", () => {
    const changes: Partial<PlanFilterParams>[] = [];
    review(DEFAULTS, changes).onChange("CLOSED");
    expect(changes).toEqual([{ reviewState: "CLOSED" }]);
  });

  test("clicking the chosen state again returns to Open", () => {
    const changes: Partial<PlanFilterParams>[] = [];
    const category = review({ ...DEFAULTS, reviewState: "APPROVED" }, changes);
    category.onChange(nextSingleValue("APPROVED", "APPROVED", category.defaultValue));
    category.onChange("ALL");
    expect(changes).toEqual([{ reviewState: "OPEN" }, { reviewState: "ALL" }]);
  });

  test("clearing every filter keeps the review on its default", () => {
    expect(NO_PLAN_FILTERS.reviewState).toBe(DEFAULT_REVIEW_STATE);
  });
});
