import { describe, expect, test } from "bun:test";

import en from "../../locales/en.json";
import nl from "../../locales/nl.json";
import tr from "../../locales/tr.json";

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

describe("inbox messages", () => {
  test("reads the argument names of a message", () => {
    expect(
      placeholdersOf("{name}: {count, plural, one {# new item} other {# new items}} {name}")
    ).toEqual(["count", "name"]);
  });

  test.each([
    ["nl", nl],
    ["tr", tr],
  ])("%s has the keys and placeholders of en", (_locale, messages) => {
    const expected = shapeOf(en.inbox);

    expect(Object.keys(expected)).toContain("errors.markRead");
    expect(shapeOf(messages.inbox)).toEqual(expected);
  });
});
