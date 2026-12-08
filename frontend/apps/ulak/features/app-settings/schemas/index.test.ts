import { describe, expect, test } from "bun:test";
import {
  KEY_PREFIX_PATTERN,
  KeySequenceKind,
  KeySequenceKindSchema,
  createKeyPrefixFormSchema,
  keySequencePrefixSchema,
  keySequencePrefixesUpdateRequestSchema,
} from ".";

const schema = createKeyPrefixFormSchema("prefixInvalid");

function parse(prefix: string) {
  return schema.safeParse({ prefix });
}

describe("createKeyPrefixFormSchema", () => {
  test("upper-cases and trims a valid prefix", () => {
    const result = parse("  kse ");
    expect(result.success).toBe(true);
    expect(result.data?.prefix).toBe("KSE");
  });

  test("accepts 2 and 10 characters and digits after the first letter", () => {
    for (const prefix of ["KV", "A1", "ABCDEFGHIJ", "K9X"])
      expect(parse(prefix).success).toBe(true);
  });

  test("refuses one character, eleven characters, a leading digit and a dash with the given message", () => {
    for (const prefix of ["K", "ABCDEFGHIJK", "1AB", "KVE-X", "", "   ", "K V"]) {
      const result = parse(prefix);
      expect(result.success).toBe(false);
      expect(result.error?.issues[0]?.message).toBe("prefixInvalid");
    }
  });

  test("follows the backend rule", () => {
    expect(KEY_PREFIX_PATTERN.source).toBe("^[A-Z][A-Z0-9]{1,9}$");
  });
});

describe("KeySequenceKindSchema", () => {
  test("holds the seven kinds in the API's order", () => {
    expect(KeySequenceKindSchema.options).toEqual([
      "CONTROL",
      "ASSET",
      "RISK",
      "EVIDENCE",
      "POLICY",
      "VULNERABILITY",
      "PLAYBOOK",
    ]);
    expect(KeySequenceKind.POLICY).toBe("POLICY");
    expect(KeySequenceKindSchema.safeParse("UNKNOWN").success).toBe(false);
  });
});

describe("keySequencePrefixSchema", () => {
  test("parses one entry of the response", () => {
    expect(keySequencePrefixSchema.parse({ kind: "CONTROL", prefix: "KCTL" })).toEqual({
      kind: "CONTROL",
      prefix: "KCTL",
    });
    expect(keySequencePrefixSchema.safeParse({ kind: "CONTROL" }).success).toBe(false);
  });
});

describe("keySequencePrefixesUpdateRequestSchema", () => {
  test("needs at least one prefix", () => {
    expect(
      keySequencePrefixesUpdateRequestSchema.safeParse({
        prefixes: [{ kind: "POLICY", prefix: "KPOL" }],
      }).success
    ).toBe(true);
    expect(keySequencePrefixesUpdateRequestSchema.safeParse({ prefixes: [] }).success).toBe(false);
  });
});
