import { describe, expect, test } from "bun:test";
import { exactMatch } from "./exact-match";

const keyOf = (ticket: { key: string }) => ticket.key;

describe("exactMatch", () => {
  test("is null for an empty or missing list", () => {
    expect(exactMatch([], "OPS-1", keyOf)).toBeNull();
    expect(exactMatch(undefined, "OPS-1", keyOf)).toBeNull();
    expect(exactMatch(null, "OPS-1", keyOf)).toBeNull();
  });

  test("is the only item, whatever its case", () => {
    expect(exactMatch([{ key: "OPS-1" }], "ops-1", keyOf)).toEqual({ key: "OPS-1" });
  });

  test("of two items that differ in case, is the one spelled as asked", () => {
    expect(exactMatch([{ key: "ops-1" }, { key: "OPS-1" }], "OPS-1", keyOf)).toEqual({ key: "OPS-1" });
  });

  test("of two items spelled otherwise, is null: the value is ambiguous", () => {
    expect(exactMatch([{ key: "ops-1" }, { key: "OPS-1" }], "Ops-1", keyOf)).toBeNull();
  });
});
