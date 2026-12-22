import { describe, expect, test } from "bun:test";

import type { MentionKey } from "../schemas";
import { uniqueMentionKeys } from "./mention-keys";

const ID_A = "aaaaaaaa-1111-1111-1111-111111111111";
const ID_B = "bbbbbbbb-1111-1111-1111-111111111111";

describe("uniqueMentionKeys", () => {
  test("gives an empty list for no items", () => {
    expect(uniqueMentionKeys([])).toEqual([]);
  });

  test("keeps one item per type and id", () => {
    expect(
      uniqueMentionKeys([
        { type: "TICKET", id: ID_A },
        { type: "TICKET", id: ID_A },
        { type: "USER", id: ID_A },
      ])
    ).toEqual([
      { type: "TICKET", id: ID_A },
      { type: "USER", id: ID_A },
    ]);
  });

  test("treats ids that differ only in case as one, in lower case", () => {
    expect(
      uniqueMentionKeys([
        { type: "TICKET", id: ID_A.toUpperCase() },
        { type: "TICKET", id: ID_A },
      ])
    ).toEqual([{ type: "TICKET", id: ID_A }]);
  });

  test("sorts by type, then by id, and leaves the input as it was", () => {
    const items: readonly MentionKey[] = Object.freeze<MentionKey[]>([
      { type: "USER", id: ID_A },
      { type: "DOCUMENT", id: ID_B },
      { type: "DOCUMENT", id: ID_A.toUpperCase() },
    ]);
    const sorted: MentionKey[] = [
      { type: "DOCUMENT", id: ID_A },
      { type: "DOCUMENT", id: ID_B },
      { type: "USER", id: ID_A },
    ];

    expect(uniqueMentionKeys(items)).toEqual(sorted);
    expect(uniqueMentionKeys([...items].reverse())).toEqual(sorted);
  });

  test.each([
    ["an unknown type", { type: "INVOICE", id: ID_B }],
    ["a malformed id", { type: "TICKET", id: "OBA-1" }],
    ["an empty id", { type: "TICKET", id: "" }],
  ])("drops an item with %s and keeps the others", (_case, invalid) => {
    expect(uniqueMentionKeys([invalid as MentionKey, { type: "TICKET", id: ID_A }])).toEqual([
      { type: "TICKET", id: ID_A },
    ]);
  });
});
