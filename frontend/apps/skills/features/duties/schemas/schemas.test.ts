import { describe, expect, test } from "bun:test";
import { createTranslator, type Messages } from "next-intl";

import en from "@/locales/en.json";

import {
  DUTY_LIMITS,
  DutyStatusSchema,
  createDutyRequestSchema,
  dutyDetailResponseSchema,
  dutyJournalEntryListResponseSchema,
  dutyJournalQueryRequestSchema,
  dutyListResponseSchema,
  dutyQueryRequestSchema,
  dutyStartRequestSchema,
  type DutyListResponse,
} from ".";

const ROW: DutyListResponse = {
  id: "d-1",
  name: "Sample duty",
  status: "STOPPED",
  agent: { id: "u-1", name: "Sample agent" },
  namedUser: { id: "u-2", name: null },
  repository: { id: "r-1", name: "village" },
  workflowName: "sample-workflow",
  maxRunsPerDay: 1,
  maxTicketStartsPerWeek: 0,
  startTime: "06:30",
};

describe("duty schemas", () => {
  test("the status is ACTIVE, PAUSED or STOPPED and nothing else", () => {
    expect(DutyStatusSchema.options).toEqual(["ACTIVE", "PAUSED", "STOPPED"]);
    expect(DutyStatusSchema.safeParse("RUNNING").success).toBe(false);
  });

  test("a row takes a reference without a name; the detail adds goal and version", () => {
    const detail = { ...ROW, goal: "Sample goal", version: 3 };
    expect(dutyListResponseSchema.parse(ROW)).toEqual(ROW);
    expect(dutyDetailResponseSchema.parse(detail)).toEqual(detail);
    expect(dutyDetailResponseSchema.safeParse(ROW).success).toBe(false);
  });

  test.each([
    [{}, true],
    [{ page: 1, amount: 50 }, true],
    [{ page: 0 }, false],
    [{ amount: 51 }, false],
  ])("the query %j is accepted: %p", (query, accepted) => {
    expect(dutyQueryRequestSchema.safeParse(query).success).toBe(accepted);
  });

  test.each([
    [{}, true],
    [{ page: 1 }, true],
    [{ page: 10000, amount: 50 }, true],
    [{ page: 0 }, false],
    [{ page: 10001 }, false],
    [{ amount: 51 }, false],
  ])("the journal query %j is accepted: %p", (query, accepted) => {
    expect(dutyJournalQueryRequestSchema.safeParse(query).success).toBe(accepted);
  });

  // A served text can be longer than the stored one, so a row has no maximum length.
  test("a journal row takes long texts and needs an instant with a zone", () => {
    const entry = {
      id: "e-1",
      runId: "run-1",
      createdAt: "2026-12-28T22:15:00Z",
      observation: "o".repeat(2001),
      action: "a".repeat(2001),
      reason: "r".repeat(2001),
    };
    expect(dutyJournalEntryListResponseSchema.parse(entry)).toEqual(entry);
    const local = { ...entry, createdAt: "2026-12-28T22:15:00" };
    expect(dutyJournalEntryListResponseSchema.safeParse(local).success).toBe(false);
  });

  test("a start needs the version", () => {
    expect(dutyStartRequestSchema.parse({ version: 0 })).toEqual({ version: 0 });
    expect(dutyStartRequestSchema.safeParse({}).success).toBe(false);
  });
});

// Built with the real English messages, so each refusal is checked as a form shows it
// and a message key that does not exist fails here.
const messages: Messages = en;
const dutyRequestSchema = createDutyRequestSchema(
  createTranslator({ locale: "en", messages, namespace: "duties" })
);

const INPUT = {
  name: " Sample duty ",
  goal: "  Sample goal\n",
  workflowName: "sample-workflow",
  maxRunsPerDay: "3",
  maxTicketStartsPerWeek: "5",
  agentUserId: "u-1",
  namedUserId: "u-2",
  repositoryId: "r-1",
  startTime: "06:30",
};

type Field = keyof typeof INPUT;

/** Every refusal of the input with one field replaced, as `[field, text]`. */
const refusals = (field: Field, value: string) => {
  const result = dutyRequestSchema.safeParse({ ...INPUT, [field]: value });
  return (result.error?.issues ?? []).map((issue) => [issue.path.join("."), issue.message]);
};

const HIDDEN =
  "This text holds a character that cannot be seen or that changes how text is shown. Remove it, or type the text again.";
const WORKFLOW =
  "Use 1 to 64 lowercase letters, digits and hyphens, starting with a letter or digit.";
const RUNS = "Enter a whole number from 1 to 10.";
const TICKET_STARTS = "Enter a whole number from 0 to 20.";
const TIME = "Enter a time from 00:00 to 23:59.";

describe("duty request", () => {
  test("a valid input gives the request body: limits as numbers, texts as typed", () => {
    expect(dutyRequestSchema.parse(INPUT)).toEqual({
      ...INPUT,
      maxRunsPerDay: 3,
      maxTicketStartsPerWeek: 5,
    });
  });

  test("the limits are those of the server", () => {
    expect(DUTY_LIMITS).toEqual({
      nameMax: 120,
      goalMax: 4000,
      runsPerDayMin: 1,
      runsPerDayMax: 10,
      ticketStartsPerWeekMin: 0,
      ticketStartsPerWeekMax: 20,
    });
  });

  const texts = [
    {
      field: "name",
      max: 120,
      required: "Give the duty a name.",
      tooLong: "A name has at most 120 characters.",
    },
    {
      field: "goal",
      max: 4000,
      required: "Describe the goal.",
      tooLong: "A goal has at most 4000 characters.",
    },
  ] as const;

  for (const { field, max, required, tooLong } of texts) {
    test(`the ${field} holds at most ${max} characters, spaces around it included`, () => {
      expect(refusals(field, "x".repeat(max))).toEqual([]);
      expect(refusals(field, "x".repeat(max + 1))).toEqual([[field, tooLong]]);
      expect(refusals(field, ` ${"x".repeat(max - 2)} `)).toEqual([]);
      expect(refusals(field, ` ${"x".repeat(max - 1)} `)).toEqual([[field, tooLong]]);
    });

    test.each([
      ["empty", ""],
      ["blank", " \t\n"],
      ["only no-break spaces", "\u00A0\u00A0"],
    ])(`a ${field} that is %s is refused`, (_case, value) => {
      expect(refusals(field, value)).toEqual([[field, required]]);
    });

    test.each([
      ["a null character", "\u0000"],
      ["a zero-width space", "\u200B"],
      ["a direction override", "\u202E"],
      ["a private use character", "\uE000"],
      ["an unpaired surrogate", "\uD800"],
      ["a line separator", "\u2028"],
      ["a paragraph separator", "\u2029"],
      ["a grapheme joiner", "\u034F"],
      ["a Hangul filler", "\u3164"],
      ["a blank Braille cell", "\u2800"],
      ["a variation selector", "\u2764\uFE0F"],
      ["a Khitan filler", "\u{16FE4}"],
      ["a null notehead", "\u{1D159}"],
      ["a tag character", "\u{E0041}"],
      ["a Hangul choseong filler", "\u115F"],
      ["a Hangul jungseong filler", "\u1160"],
      ["a Khmer inherent vowel", "\u17B4"],
      ["the other Khmer inherent vowel", "\u17B5"],
      ["the first Mongolian selector", "\u180B"],
      ["the last Mongolian selector", "\u180F"],
      ["an unassigned format code point", "\u2065"],
      ["a halfwidth Hangul filler", "\uFFA0"],
      ["the first unassigned special", "\uFFF0"],
      ["the last unassigned special", "\uFFF8"],
      ["the first variation selector", "\uFE00"],
      ["the last code point of the tag block", "\u{E0FFF}"],
    ])(`a ${field} with %s is refused, each time it is checked`, (_case, character) => {
      const value = `Sample${character}text`;
      expect(refusals(field, value)).toEqual([[field, HIDDEN]]);
      expect(refusals(field, value)).toEqual([[field, HIDDEN]]);
    });

    test(`a ${field} takes line breaks, tabs, accents and plain emoji`, () => {
      expect(refusals(field, "Één\ttwee\r\ndrie\n\u{1F600}")).toEqual([]);
    });
  }

  test.each(["a", "7", "a-1-", "x".repeat(64)])("the workflow name %j is accepted", (value) => {
    expect(refusals("workflowName", value)).toEqual([]);
  });

  test.each(["", "x".repeat(65), "Sample", "-sample", "sample ", "sample\n"])(
    "the workflow name %j is refused",
    (value) => {
      expect(refusals("workflowName", value)).toEqual([["workflowName", WORKFLOW]]);
    }
  );

  test.each([
    ["maxRunsPerDay", "1", 1],
    ["maxRunsPerDay", "10", 10],
    ["maxRunsPerDay", "05", 5],
    ["maxTicketStartsPerWeek", "0", 0],
    ["maxTicketStartsPerWeek", "20", 20],
  ] as const)("%s takes %j as a number", (field, value, expected) => {
    expect(dutyRequestSchema.parse({ ...INPUT, [field]: value })[field]).toBe(expected);
  });

  const notWhole = ["", " ", "1.5", "1e1", "9".repeat(400)];
  test.each([
    ...["0", "11", ...notWhole].map((value) => ["maxRunsPerDay", value, RUNS] as const),
    ...["-1", "21", ...notWhole].map(
      (value) => ["maxTicketStartsPerWeek", value, TICKET_STARTS] as const
    ),
  ])("%s refuses %j", (field, value, message) => {
    expect(refusals(field, value)).toEqual([[field, message]]);
  });

  test.each([
    ["agentUserId", "Choose the agent."],
    ["namedUserId", "Choose the person."],
    ["repositoryId", "Choose the repository."],
  ] as const)("%s must be chosen", (field, message) => {
    expect(refusals(field, "")).toEqual([[field, message]]);
  });

  test.each(["00:00", "23:59"])("the start time %s is accepted", (value) => {
    expect(refusals("startTime", value)).toEqual([]);
  });

  test.each(["", "24:00", "6:30", "06:60"])("the start time %j is refused", (value) => {
    expect(refusals("startTime", value)).toEqual([["startTime", TIME]]);
  });
});
