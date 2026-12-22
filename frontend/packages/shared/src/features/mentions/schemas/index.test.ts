import { describe, expect, test } from "bun:test";

import {
  MentionEntityType,
  mentionKeySchema,
  mentionSearchSchema,
  mentionSourceSchema,
  mentionTargetParamsSchema,
  mentionTargetSchema,
  type MentionSource,
  type MentionTarget,
} from "./index";

const target: MentionTarget = {
  type: "TICKET",
  id: "11111111-1111-1111-1111-111111111111",
  label: "OBA-1 Fix the login page",
  app: "KAZAN",
  path: "/tickets/OBA-1",
};

const source: MentionSource = { source: target, mentionedAt: "2026-03-01T10:15:30Z" };

describe("MentionEntityType", () => {
  test("holds the six types the server accepts", () => {
    expect(MentionEntityType).toEqual({
      USER: "USER",
      TICKET: "TICKET",
      COMPLIANCE_POLICY: "COMPLIANCE_POLICY",
      RELATION: "RELATION",
      DOCUMENT: "DOCUMENT",
      KALKAN_PAGE: "KALKAN_PAGE",
    });
  });
});

describe("mentionSearchSchema", () => {
  test.each([
    ["2 characters", "ab", "ab"],
    ["100 characters", "a".repeat(100), "a".repeat(100)],
    ["letters outside ASCII", "Üye öğe", "Üye öğe"],
    ["100 characters with spaces around them", ` ${"a".repeat(100)} `, "a".repeat(100)],
  ])("accepts %s", (_name, text, expected) => {
    expect(mentionSearchSchema.parse(text)).toBe(expected);
  });

  test.each([
    ["1 character", "a"],
    ["1 character with spaces around it", " a "],
    ["101 characters", "a".repeat(101)],
    ["spaces only", "    "],
    ["a null character", "ab\u0000cd"],
    ["a line break", "ab\ncd"],
    ["a C1 control character", "ab\u0085cd"],
  ])("refuses %s", (_name, text) => {
    expect(mentionSearchSchema.safeParse(text).success).toBe(false);
  });
});

describe("mentionKeySchema", () => {
  const key = { type: "TICKET", id: target.id };

  test("parses a known type with an id", () => {
    expect<unknown>(mentionKeySchema.parse(key)).toEqual(key);
  });

  test.each([
    ["type", "SOMETHING_NEW"],
    ["id", "not-an-id"],
  ])("refuses %s %p", (field, value) => {
    const result = mentionKeySchema.safeParse({ ...key, [field]: value });

    expect(result.error?.issues.map((issue) => issue.path)).toEqual([[field]]);
  });
});

describe("mentionTargetParamsSchema", () => {
  test.each([
    ["a full set of parameters", { search: "login", types: ["USER", "TICKET"], amount: 20 }],
    ["a search only", { search: "login" }],
    ["text that is still too short to send", { search: "" }],
    ["the smallest amount", { search: "login", amount: 1 }],
  ])("parses %s", (_name, params) => {
    expect<unknown>(mentionTargetParamsSchema.parse(params)).toEqual(params);
  });

  test.each([
    ["amount", 0, ["amount"]],
    ["amount", 21, ["amount"]],
    ["amount", 1.5, ["amount"]],
    ["types", ["SOMETHING_NEW"], ["types", 0]],
  ])("refuses %s %p", (field, value, path) => {
    const result = mentionTargetParamsSchema.safeParse({ search: "login", [field]: value });

    expect(result.error?.issues.map((issue) => issue.path)).toEqual([path]);
  });
});

describe("mentionTargetSchema", () => {
  test.each([
    ["a known type and app", {}],
    ["a type this client does not know", { type: "SOMETHING_NEW" }],
    ["an app this client does not know", { app: "NEW_APP" }],
    ["no app and an empty path", { type: "USER", app: null, path: "" }],
  ])("parses a target with %s", (_name, change) => {
    const changed = { ...target, ...change };

    expect(mentionTargetSchema.parse(changed)).toEqual(changed);
  });
});

describe("mentionSourceSchema", () => {
  test.each(["2026-03-01T10:15:30Z", "2026-03-01T10:15:30.123456Z"])(
    "parses a source mentioned at %s",
    (mentionedAt) => {
      const changed = { ...source, mentionedAt };

      expect(mentionSourceSchema.parse(changed)).toEqual(changed);
    }
  );

  test("refuses a time without a zone", () => {
    const result = mentionSourceSchema.safeParse({ ...source, mentionedAt: "2026-03-01T10:15:30" });

    expect(result.error?.issues.map((issue) => issue.path)).toEqual([["mentionedAt"]]);
  });
});
