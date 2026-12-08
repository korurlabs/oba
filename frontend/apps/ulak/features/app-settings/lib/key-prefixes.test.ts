import { describe, expect, test } from "bun:test";
import { prefixOf } from "./key-prefixes";

describe("prefixOf", () => {
  const prefixes = [
    { kind: "CONTROL" as const, prefix: "KCTL" },
    { kind: "VULNERABILITY" as const, prefix: "KVE" },
  ];

  test("finds the prefix of the kind", () => {
    expect(prefixOf(prefixes, "VULNERABILITY")).toBe("KVE");
    expect(prefixOf(prefixes, "CONTROL")).toBe("KCTL");
  });

  test("is empty for a kind not listed and while the list is unknown", () => {
    expect(prefixOf(prefixes, "POLICY")).toBe("");
    expect(prefixOf(undefined, "CONTROL")).toBe("");
  });
});
