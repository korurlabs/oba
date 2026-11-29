import { describe, expect, test } from "bun:test";
import {
  APP_ACCESS_DENIED,
  DEFAULT_VULNERABILITY_KEY_PREFIX,
  VULNERABILITY_KEY_PREFIX_PATTERN,
  createKazanSettingsFormSchema,
  kazanSettingsSchema,
} from ".";

const schema = createKazanSettingsFormSchema((key) => key);

function parse(prefix: string) {
  return schema.safeParse({ vulnerabilityKeyPrefix: prefix });
}

describe("createKazanSettingsFormSchema", () => {
  test("upper-cases and trims a valid prefix", () => {
    const result = parse("  kse ");
    expect(result.success).toBe(true);
    expect(result.data?.vulnerabilityKeyPrefix).toBe("KSE");
  });

  test("accepts 2 and 10 characters and digits after the first letter", () => {
    for (const prefix of ["KV", "A1", "ABCDEFGHIJ", "K9X"])
      expect(parse(prefix).success).toBe(true);
  });

  test("refuses one character, eleven characters, a leading digit and a dash", () => {
    for (const prefix of ["K", "ABCDEFGHIJK", "1AB", "KVE-X", "", "   ", "K V"]) {
      const result = parse(prefix);
      expect(result.success).toBe(false);
      expect(result.error?.issues[0]?.message).toBe("vulnerabilityKeyPrefixInvalid");
    }
  });
});

describe("constants", () => {
  test("the default prefix follows the rule", () => {
    expect(VULNERABILITY_KEY_PREFIX_PATTERN.test(DEFAULT_VULNERABILITY_KEY_PREFIX)).toBe(true);
  });

  test("the access refusal code is APP_SEC_001", () => {
    expect(APP_ACCESS_DENIED).toBe("APP_SEC_001");
  });
});

describe("kazanSettingsSchema", () => {
  test("parses the settings response", () => {
    expect(kazanSettingsSchema.parse({ vulnerabilityKeyPrefix: "KVE" })).toEqual({
      vulnerabilityKeyPrefix: "KVE",
    });
    expect(kazanSettingsSchema.safeParse({}).success).toBe(false);
  });
});
