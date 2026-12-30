import { describe, expect, test } from "bun:test";
import { createTranslator, type Messages } from "next-intl";

import type { RepositoryResponse } from "@/features/sessions/schemas";
import en from "@/locales/en.json";

import { ORGANIZATION_WIDE, type LessonFilterParams } from "../hooks/use-lesson-filter-params";
import {
  decisionChoices,
  emptyLessonsText,
  firstLine,
  hasActiveFilter,
  recordedIn,
  referenceName,
  repositoryChoices,
  repositoryText,
  toLessonQuery,
} from "./lesson-data";

const DEFAULTS: LessonFilterParams = {
  search: null,
  status: null,
  repositoryId: null,
  userId: null,
  page: 1,
};

describe("toLessonQuery", () => {
  test("the default list is the first page of 25", () => {
    expect(toLessonQuery(DEFAULTS)).toEqual({ page: 1, amount: 25 });
  });

  test("ORGANIZATION_WIDE becomes organizationWide true and sends no repositoryId", () => {
    const query = toLessonQuery({ ...DEFAULTS, repositoryId: ORGANIZATION_WIDE });
    expect(query).toEqual({ page: 1, amount: 25, organizationWide: true });
    expect("repositoryId" in query).toBe(false);
  });

  test("a repository, a user and a trimmed search are passed on", () => {
    expect(
      toLessonQuery({
        search: " flyway ",
        status: "PROPOSED",
        repositoryId: "r-1",
        userId: "u-1",
        page: 3,
      })
    ).toEqual({
      page: 3,
      amount: 25,
      repositoryId: "r-1",
      userId: "u-1",
      status: "PROPOSED",
      search: "flyway",
    });
  });

  test("empty and blank filters are left out; a page below 1 falls back to 1", () => {
    expect(
      toLessonQuery({ ...DEFAULTS, search: "  ", repositoryId: "", userId: "", page: 0 })
    ).toEqual({
      page: 1,
      amount: 25,
    });
  });
});

// The real English messages, typed as the app's provider types them, so each
// text is checked as a reader sees it.
const messages: Messages = en;
const t = createTranslator({ locale: "en", messages, namespace: "lessons" });

describe("empty list text", () => {
  /** An empty lesson list says why: a filter, a later page, or no lesson yet. */
  test("a filter, a later page and a fresh organization each have their own text", () => {
    expect(hasActiveFilter(DEFAULTS)).toBe(false);
    expect(hasActiveFilter({ ...DEFAULTS, userId: "u-1" })).toBe(true);
    expect(hasActiveFilter({ ...DEFAULTS, status: "PROPOSED" })).toBe(true);
    expect(emptyLessonsText(t, { ...DEFAULTS, search: "x" })).toBe(
      "No lesson matches these filters."
    );
    expect(emptyLessonsText(t, { ...DEFAULTS, page: 2 })).toBe("This page holds no lesson.");
    expect(emptyLessonsText(t, DEFAULTS)).toBe("No lesson recorded yet.");
  });
});

describe("names and texts", () => {
  /** A name the API no longer knows reads as the fallback word, never as an id fragment. */
  test("a reference without a name shows the fallback word", () => {
    expect(referenceName({ id: "abcdef123456", name: "Ada" }, "A former member")).toBe("Ada");
    expect(referenceName({ id: "abcdef123456", name: null }, "A former member")).toBe(
      "A former member"
    );
    expect(referenceName({ id: "abcdef123456", name: "  " }, "A former member")).toBe(
      "A former member"
    );
  });

  /** A lesson without a repository applies to every repository, one with a repository reads by name. */
  test("a lesson without a repository is organization-wide", () => {
    expect(repositoryText(t, null)).toBe("Organization-wide");
    expect(repositoryText(t, undefined)).toBe("Organization-wide");
    expect(repositoryText(t, { id: "r-1", name: "village" })).toBe("village");
    expect(repositoryText(t, { id: "r-1", name: null })).toBe("A deleted repository");
  });

  test("firstLine skips blank lines and trims", () => {
    expect(firstLine("\n  \n  Apply it.  \nSecond")).toBe("Apply it.");
    expect(firstLine("   \n")).toBe("");
  });

  /** The list shows the body's first line as text, so markdown line markers are dropped. */
  test("firstLine drops heading, bullet, number and quote markers", () => {
    expect(firstLine("## Why\nBecause")).toBe("Why");
    expect(firstLine("- step 1")).toBe("step 1");
    expect(firstLine("* step 1")).toBe("step 1");
    expect(firstLine("2. Run it")).toBe("Run it");
    expect(firstLine("> - quoted item")).toBe("quoted item");
    expect(firstLine("#\nText")).toBe("#");
    expect(firstLine("-5 degrees")).toBe("-5 degrees");
  });

  /** A known session links; a session id Skills never recorded and no id at all read differently. */
  test("recordedIn tells a session, an unknown session and none apart", () => {
    const session = { id: "s", sessionId: "c-1", title: "Fix tests" };
    expect(recordedIn({ claudeSessionId: "c-1", session })).toEqual({ kind: "session", session });
    expect(recordedIn({ claudeSessionId: "c-1", session: null })).toEqual({
      kind: "unknownSession",
    });
    expect(recordedIn({ claudeSessionId: null, session: null })).toEqual({ kind: "none" });
    expect(recordedIn({})).toEqual({ kind: "none" });
  });
});

describe("decisionChoices", () => {
  test("a proposed lesson is approved or rejected, an approved one approved again or retired", () => {
    expect(decisionChoices("PROPOSED")).toEqual(["APPROVE", "REJECT"]);
    expect(decisionChoices("APPROVED")).toEqual(["APPROVE", "RETIRE"]);
  });

  test("a rejected or retired lesson takes no decision", () => {
    expect(decisionChoices("REJECTED")).toEqual([]);
    expect(decisionChoices("RETIRED")).toEqual([]);
  });
});

describe("repositoryChoices", () => {
  const repo = (id: string, name: string, status: string): RepositoryResponse =>
    ({ id, name, status }) as RepositoryResponse;
  const repositories = [
    repo("r-b", "beta", "ACTIVE"),
    repo("r-a", "alpha", "ACTIVE"),
    repo("r-x", "archived", "ARCHIVED"),
  ];

  test("archived repositories are left out and the rest sorted by name", () => {
    expect(repositoryChoices(repositories, null, "A deleted repository")).toEqual([
      { id: "r-a", name: "alpha" },
      { id: "r-b", name: "beta" },
    ]);
  });

  test("the lesson's own archived repository stays", () => {
    expect(
      repositoryChoices(repositories, { id: "r-x", name: "archived" }, "A deleted repository")
    ).toEqual([
      { id: "r-a", name: "alpha" },
      { id: "r-x", name: "archived" },
      { id: "r-b", name: "beta" },
    ]);
  });

  test("the lesson's repository is kept while the list has not loaded", () => {
    expect(repositoryChoices([], { id: "r-1", name: "village" }, "A deleted repository")).toEqual([
      { id: "r-1", name: "village" },
    ]);
    expect(
      repositoryChoices([], { id: "abcdef123456", name: null }, "A deleted repository")
    ).toEqual([{ id: "abcdef123456", name: "A deleted repository" }]);
  });
});
