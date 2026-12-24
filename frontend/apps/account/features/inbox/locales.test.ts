import { describe, expect, test } from "bun:test";

import en from "@/locales/en.json";
import nl from "@/locales/nl.json";
import tr from "@/locales/tr.json";

/** The argument names of a message, such as `count` in `{count, plural, ...}`. */
function placeholdersOf(message: string): string[] {
  const names = [...message.matchAll(/\{\s*(\w+)\s*[,}]/g)].map((match) => match[1] as string);
  return [...new Set(names)].sort();
}

/** Every message of a block as its dotted key and the placeholders it takes. */
function shapeOf(block: object, prefix = ""): Record<string, string[]> {
  return Object.fromEntries(
    Object.entries(block).flatMap(([key, value]) =>
      typeof value === "string"
        ? [[prefix + key, placeholdersOf(value)]]
        : Object.entries(shapeOf(value as object, `${prefix}${key}.`))
    )
  );
}

describe("notifications messages", () => {
  test.each([
    ["nl", nl],
    ["tr", tr],
  ])("%s has the keys and placeholders of en", (_locale, messages) => {
    const expected = shapeOf(en.notifications);

    expect(expected["pagination.summary"]).toEqual(["page", "pages", "total"]);
    expect(shapeOf(messages.notifications)).toEqual(expected);
  });

  // The app's messages are merged over the shared ones by top-level key only,
  // so an `inbox` block here would replace every shared inbox message.
  test.each([
    ["en", en],
    ["nl", nl],
    ["tr", tr],
  ])("%s has no inbox block of its own", (_locale, messages) => {
    expect(Object.keys(messages)).not.toContain("inbox");
  });
});
