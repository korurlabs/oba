import { describe, expect, test } from "bun:test";
import {
  APP_ACCESS_DENIED,
  CONTROL_KEY_PREFIX_PATTERN,
  DEFAULT_CONTROL_KEY_PREFIX,
  DEFAULT_POLICY_KEY_PREFIX,
  POLICY_KEY_PREFIX_PATTERN,
  DEFAULT_VULNERABILITY_KEY_PREFIX,
  VULNERABILITY_KEY_PREFIX_PATTERN,
  complianceSettingsSchema,
  createComplianceSettingsFormSchema,
  createKazanSettingsFormSchema,
  createPolicyKeySettingsFormSchema,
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

describe("createComplianceSettingsFormSchema", () => {
  const complianceSchema = createComplianceSettingsFormSchema((key) => key);

  test("upper-cases and trims a valid prefix", () => {
    const result = complianceSchema.safeParse({ controlKeyPrefix: "  kctl " });
    expect(result.success).toBe(true);
    expect(result.data?.controlKeyPrefix).toBe("KCTL");
  });

  test("accepts 2 and 10 characters and digits after the first letter", () => {
    for (const prefix of ["KC", "A1", "ABCDEFGHIJ", "K9X"])
      expect(complianceSchema.safeParse({ controlKeyPrefix: prefix }).success).toBe(true);
  });

  test("refuses one character, eleven characters, a leading digit and a dash", () => {
    for (const prefix of ["K", "ABCDEFGHIJK", "1AB", "KCTL-X", "", "   ", "K C"]) {
      const result = complianceSchema.safeParse({ controlKeyPrefix: prefix });
      expect(result.success).toBe(false);
      expect(result.error?.issues[0]?.message).toBe("controlKeyPrefixInvalid");
    }
  });

  test("follows the backend rule, the same as the vulnerability one, and the default fits it", () => {
    expect(CONTROL_KEY_PREFIX_PATTERN.source).toBe("^[A-Z][A-Z0-9]{1,9}$");
    expect(CONTROL_KEY_PREFIX_PATTERN.source).toBe(VULNERABILITY_KEY_PREFIX_PATTERN.source);
    expect(DEFAULT_CONTROL_KEY_PREFIX).toBe("KCTL");
    expect(CONTROL_KEY_PREFIX_PATTERN.test(DEFAULT_CONTROL_KEY_PREFIX)).toBe(true);
  });
});

describe("complianceSettingsSchema", () => {
  test("parses the compliance settings response", () => {
    expect(
      complianceSettingsSchema.parse({ controlKeyPrefix: "KCTL", policyKeyPrefix: "KPOL" })
    ).toEqual({ controlKeyPrefix: "KCTL", policyKeyPrefix: "KPOL" });
    expect(complianceSettingsSchema.safeParse({ controlKeyPrefix: "KCTL" }).success).toBe(false);
    expect(complianceSettingsSchema.safeParse({}).success).toBe(false);
  });
});

describe("createPolicyKeySettingsFormSchema", () => {
  const policySchema = createPolicyKeySettingsFormSchema((key) => key);

  test("trims and upper-cases the typed prefix", () => {
    const result = policySchema.safeParse({ policyKeyPrefix: "  kpol " });
    expect(result.success).toBe(true);
    expect(result.data?.policyKeyPrefix).toBe("KPOL");
  });

  test("refuses a prefix outside the rule with the policy message", () => {
    for (const prefix of ["K", "1AB", "KPOL-X", "ABCDEFGHIJK"]) {
      const result = policySchema.safeParse({ policyKeyPrefix: prefix });
      expect(result.success).toBe(false);
      expect(result.error?.issues[0]?.message).toBe("policyKeyPrefixInvalid");
    }
  });

  test("follows the backend rule and the default fits it", () => {
    expect(POLICY_KEY_PREFIX_PATTERN.source).toBe("^[A-Z][A-Z0-9]{1,9}$");
    expect(DEFAULT_POLICY_KEY_PREFIX).toBe("KPOL");
    expect(POLICY_KEY_PREFIX_PATTERN.test(DEFAULT_POLICY_KEY_PREFIX)).toBe(true);
  });
});
