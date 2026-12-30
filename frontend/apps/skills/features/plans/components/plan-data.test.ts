import { describe, expect, test } from "bun:test";
import { createTranslator, type Messages } from "next-intl";

import en from "@/locales/en.json";

import type { PlanFilterParams } from "../hooks/use-plan-filter-params";
import {
  REVIEW_VARIANTS,
  emptyPlansText,
  hasActiveFilter,
  planUserIsAgent,
  referenceName,
  toPlanQuery,
} from "./plan-data";

const DEFAULTS: PlanFilterParams = {
  search: null,
  repositoryId: null,
  packId: null,
  kind: null,
  reviewState: "OPEN",
  userId: null,
  page: 1,
};

describe("toPlanQuery", () => {
  test("the default list asks for open plans, 25 a page", () => {
    expect(toPlanQuery(DEFAULTS)).toEqual({ page: 1, amount: 25, reviewState: "OPEN" });
  });

  test("All sends no review state; every other filter is passed on, the search trimmed", () => {
    expect(
      toPlanQuery({
        search: " skills ",
        repositoryId: "r-1",
        packId: "s-1",
        kind: "SPEC",
        reviewState: "ALL",
        userId: "a-1",
        page: 3,
      })
    ).toEqual({
      page: 3,
      amount: 25,
      kind: "SPEC",
      repositoryId: "r-1",
      packId: "s-1",
      userId: "a-1",
      search: "skills",
    });
  });

  test("a page below 1 falls back to the first", () => {
    expect(toPlanQuery({ ...DEFAULTS, page: 0 }).page).toBe(1);
  });
});

// The real English messages, so each text is checked as a reader sees it.
const messages: Messages = en;
const t = createTranslator({ locale: "en", messages, namespace: "plans" });

describe("empty list text", () => {
  /** An organization without plans is told how plans appear, whatever the filters. */
  test("an organization without plans says how plans appear", () => {
    expect(emptyPlansText(t, DEFAULTS, false)).toBe(t("list.noPlans"));
    expect(emptyPlansText(t, { ...DEFAULTS, kind: "SPEC" }, false)).toBe(t("list.noPlans"));
  });

  /** With plans, or before they are known, the default open list says none waits for review, and any other filter says none matches. */
  test("with plans, the default list says none waits; a filtered one says none matches", () => {
    expect(emptyPlansText(t, DEFAULTS, true)).toBe("No plan waits for review.");
    expect(emptyPlansText(t, DEFAULTS, undefined)).toBe("No plan waits for review.");
    expect(emptyPlansText(t, { ...DEFAULTS, reviewState: "ALL" }, true)).toBe(
      "No plan matches these filters."
    );
    expect(emptyPlansText(t, { ...DEFAULTS, search: "x" }, true)).toBe(
      "No plan matches these filters."
    );
  });
});

describe("filters and names", () => {
  test("only a filter beyond the default of open plans is active", () => {
    expect(hasActiveFilter(DEFAULTS)).toBe(false);
    expect(hasActiveFilter({ ...DEFAULTS, page: 4 })).toBe(false);
    expect(hasActiveFilter({ ...DEFAULTS, reviewState: "APPROVED" })).toBe(true);
    expect(hasActiveFilter({ ...DEFAULTS, userId: "a-1" })).toBe(true);
  });

  /** A closed plan, one whose session ended before anyone decided, reads as not reviewed in the neutral badge, says it can still be decided, and works as a list filter that counts as an active filter. */
  test("a closed plan reads as not reviewed, in the neutral badge, apart from the open ones", () => {
    expect(REVIEW_VARIANTS.CLOSED).toBe("muted");
    expect(t("reviewStateLabel.CLOSED")).toBe("Not reviewed");
    expect(t("reviewStateHint.CLOSED")).toContain("You can still approve it");
    expect(t("reviewStateLabel.OPEN")).toBe("Waiting for review");
    expect(toPlanQuery({ ...DEFAULTS, reviewState: "CLOSED" }).reviewState).toBe("CLOSED");
    expect(hasActiveFilter({ ...DEFAULTS, reviewState: "CLOSED" })).toBe(true);
  });

  test("a reference without a name shows the start of its id", () => {
    expect(referenceName({ id: "0b8e5f4a-6c2d", name: "village" })).toBe("village");
    expect(referenceName({ id: "0b8e5f4a-6c2d", name: null })).toBe("0b8e5f4a");
  });

  /**
   * The author's own kind decides where the author links; an answer without
   * it falls back to the plan's kind, as an agent plan is written by its agent.
   */
  test("the author is an agent by the user's kind, else by the plan's kind", () => {
    expect(planUserIsAgent({ kind: "SESSION", user: { id: "u", userKind: "AGENT" } })).toBe(true);
    expect(planUserIsAgent({ kind: "AGENT", user: { id: "u", userKind: "HUMAN" } })).toBe(false);
    expect(planUserIsAgent({ kind: "AGENT", user: { id: "u" } })).toBe(true);
    expect(planUserIsAgent({ kind: "SESSION", user: { id: "u", userKind: null } })).toBe(false);
  });
});
