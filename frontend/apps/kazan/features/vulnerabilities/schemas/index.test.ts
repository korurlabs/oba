import { describe, expect, test } from "bun:test";
import {
  VULNERABILITY_DESCRIPTION_MAX_LENGTH,
  VULNERABILITY_TITLE_MAX_LENGTH,
  createVulnerabilityFormSchema,
  hasOneDecimalAtMost,
  vulnerabilityListParamsSchema,
  vulnerabilityRequestSchema,
  vulnerabilitySchema,
  vulnerabilityStatusRequestSchema,
} from ".";

const t = (key: string) => key;
const form = createVulnerabilityFormSchema(t);
const valid = { title: "Log4j", description: "", impactScore: "9.7", status: "OPEN" };

function messages(input: unknown): string[] {
  const result = form.safeParse(input);
  return result.success ? [] : result.error.issues.map((issue) => issue.message);
}

describe("hasOneDecimalAtMost", () => {
  test("accepts whole numbers and one decimal, including 9.7 whose binary value is inexact", () => {
    for (const score of [0, 4, 9.7, 0.1, 10, 6.9]) expect(hasOneDecimalAtMost(score)).toBe(true);
  });

  test("refuses two decimals", () => {
    for (const score of [9.75, 0.05, 3.99]) expect(hasOneDecimalAtMost(score)).toBe(false);
  });
});

describe("vulnerabilityRequestSchema", () => {
  const base = { title: "Log4j", impactScore: 9.7 };

  test("accepts the bounds 0.0 and 10.0 and an optional description and status", () => {
    expect(vulnerabilityRequestSchema.safeParse({ ...base, impactScore: 0 }).success).toBe(true);
    expect(vulnerabilityRequestSchema.safeParse({ ...base, impactScore: 10 }).success).toBe(true);
    expect(
      vulnerabilityRequestSchema.safeParse({ ...base, description: null, status: null }).success
    ).toBe(true);
  });

  test("refuses a score with two decimals, below 0 and above 10", () => {
    for (const impactScore of [9.75, -0.1, 10.1]) {
      expect(vulnerabilityRequestSchema.safeParse({ ...base, impactScore }).success).toBe(false);
    }
  });

  test("refuses a blank title, one over the limit, and an unknown status", () => {
    expect(vulnerabilityRequestSchema.safeParse({ ...base, title: "   " }).success).toBe(false);
    expect(
      vulnerabilityRequestSchema.safeParse({
        ...base,
        title: "a".repeat(VULNERABILITY_TITLE_MAX_LENGTH + 1),
      }).success
    ).toBe(false);
    expect(vulnerabilityRequestSchema.safeParse({ ...base, status: "DONE" }).success).toBe(false);
  });

  test("refuses a description over the limit", () => {
    expect(
      vulnerabilityRequestSchema.safeParse({
        ...base,
        description: "a".repeat(VULNERABILITY_DESCRIPTION_MAX_LENGTH + 1),
      }).success
    ).toBe(false);
  });
});

describe("vulnerabilityStatusRequestSchema", () => {
  test("takes a known status only", () => {
    expect(vulnerabilityStatusRequestSchema.safeParse({ status: "RESOLVED" }).success).toBe(true);
    expect(vulnerabilityStatusRequestSchema.safeParse({ status: "CLOSED" }).success).toBe(false);
  });
});

describe("vulnerabilityListParamsSchema", () => {
  const base = { page: 1, amount: 10, sortBy: "impactScore", sortDirection: "desc" };

  test("accepts a page of 1 to 50 rows with filters", () => {
    expect(
      vulnerabilityListParamsSchema.safeParse({
        ...base,
        amount: 50,
        statuses: ["OPEN"],
        severities: ["CRITICAL", "HIGH"],
      }).success
    ).toBe(true);
  });

  test("refuses page 0, 51 rows, an unknown direction and an unknown severity", () => {
    for (const bad of [
      { page: 0 },
      { amount: 51 },
      { sortDirection: "up" },
      { severities: ["SEVERE"] },
    ]) {
      expect(vulnerabilityListParamsSchema.safeParse({ ...base, ...bad }).success).toBe(false);
    }
  });
});

describe("createVulnerabilityFormSchema", () => {
  test("turns the typed score into a number", () => {
    const result = form.parse(valid);
    expect(result.impactScore).toBe(9.7);
  });

  test("reads a comma as the decimal point", () => {
    expect(form.parse({ ...valid, impactScore: "9,7" }).impactScore).toBe(9.7);
  });

  test("accepts a whole score and a number value, and trims the text", () => {
    expect(form.parse({ ...valid, impactScore: " 10 " }).impactScore).toBe(10);
    expect(form.parse({ ...valid, impactScore: 4 }).impactScore).toBe(4);
    expect(form.parse({ ...valid, title: "  Log4j  " }).title).toBe("Log4j");
  });

  test("refuses 9.75 and 9,75 with the format message", () => {
    expect(messages({ ...valid, impactScore: "9.75" })).toEqual(["errors.impactScoreFormat"]);
    expect(messages({ ...valid, impactScore: "9,75" })).toEqual(["errors.impactScoreFormat"]);
  });

  test("refuses text, a negative score and an empty score", () => {
    expect(messages({ ...valid, impactScore: "high" })).toEqual(["errors.impactScoreFormat"]);
    expect(messages({ ...valid, impactScore: "-1" })).toEqual(["errors.impactScoreFormat"]);
    expect(messages({ ...valid, impactScore: "  " })).toContain("errors.impactScoreRequired");
  });

  test("refuses a score above 10 with the range message", () => {
    expect(messages({ ...valid, impactScore: "10.1" })).toEqual(["errors.impactScoreRange"]);
    expect(messages({ ...valid, impactScore: "11" })).toEqual(["errors.impactScoreRange"]);
  });

  test("requires a title and caps title and description", () => {
    expect(messages({ ...valid, title: "  " })).toEqual(["errors.titleRequired"]);
    expect(messages({ ...valid, title: "a".repeat(VULNERABILITY_TITLE_MAX_LENGTH + 1) })).toEqual([
      "errors.titleTooLong",
    ]);
    expect(
      messages({
        ...valid,
        description: "a".repeat(VULNERABILITY_DESCRIPTION_MAX_LENGTH + 1),
      })
    ).toEqual(["errors.descriptionTooLong"]);
  });
});

describe("vulnerabilitySchema", () => {
  const row = {
    id: "id-1",
    key: "KVE-01",
    number: 1,
    title: "Log4j",
    description: null,
    impactScore: 9.7,
    severity: "CRITICAL",
    status: "OPEN",
    createdById: null,
    createdByFirstName: null,
    createdByLastName: null,
    createdAt: "2026-11-29T08:00:00Z",
    updatedAt: "2026-11-29T08:00:00Z",
  };

  test("parses a response row", () => {
    expect(vulnerabilitySchema.safeParse(row).success).toBe(true);
  });

  test("refuses an unknown severity", () => {
    expect(vulnerabilitySchema.safeParse({ ...row, severity: "SEVERE" }).success).toBe(false);
  });
});
