import { describe, expect, test } from "bun:test";

import { MentionEntityTypeSchema } from "../schemas";
import { MENTION_TYPE_ICONS, mentionTypeName } from "./mention-type";

describe("mentionTypeName", () => {
  test.each(MentionEntityTypeSchema.options)("gives %s its own name", (type) => {
    expect(mentionTypeName(type)).toBe(type);
  });

  test.each(["INVOICE", "ticket", "", "constructor"])("gives OTHER for %p", (type) => {
    expect(mentionTypeName(type)).toBe("OTHER");
  });
});

describe("MENTION_TYPE_ICONS", () => {
  test("has a different icon for each known type and for OTHER", () => {
    const names = [...MentionEntityTypeSchema.options, "OTHER"];

    expect(Object.keys(MENTION_TYPE_ICONS).sort()).toEqual(names.sort());
    expect(new Set(Object.values(MENTION_TYPE_ICONS)).size).toBe(names.length);
  });
});
