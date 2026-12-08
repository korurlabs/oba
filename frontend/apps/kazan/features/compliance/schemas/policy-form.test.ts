import { describe, expect, test } from "bun:test";
import en from "@/locales/en.json";
import {
  POLICY_BODY_MAX_LENGTH,
  POLICY_OWNER_ROLE_MAX_LENGTH,
  POLICY_TITLE_MAX_LENGTH,
  createPolicyFormSchema,
  type PolicyFormInput,
} from ".";
import {
  policyFormDefaults,
  policyFormToRequest,
  policyFormToUpdateRequest,
} from "../lib/register-forms";
import { makePolicyDetail } from "../testing/make-policy";

const errors = en.compliance.policies.errors;

// The translator is the real `compliance` message tree, read by dotted key.
function t(key: string): string {
  let node: unknown = en.compliance;
  for (const part of key.split(".")) node = (node as Record<string, unknown>)[part];
  return node as string;
}
const schema = createPolicyFormSchema(t);

function valid(overrides: Partial<PolicyFormInput> = {}): PolicyFormInput {
  return {
    title: "Access control policy",
    ownerRole: "CISO",
    body: "# Access",
    controlIds: [],
    ...overrides,
  };
}

/** The messages the schema reports for one field. */
function messages(input: PolicyFormInput, field: string): string[] {
  const result = schema.safeParse(input);
  if (result.success) return [];
  return result.error.issues.filter((i) => i.path[0] === field).map((i) => i.message);
}

describe("policy form validation", () => {
  test("accepts a complete policy", () => {
    expect(schema.safeParse(valid()).success).toBe(true);
  });

  test("a new policy starts with the CISO as owner", () => {
    expect(policyFormDefaults()).toEqual({
      title: "",
      ownerRole: "CISO",
      body: "",
      controlIds: [],
    });
  });

  test("the title is required, also when it is only spaces", () => {
    expect(messages(valid({ title: "" }), "title")).toContain(errors.titleRequired);
    expect(messages(valid({ title: "   " }), "title")).toContain(errors.titleRequired);
  });

  test("the title may hold its maximum and no more", () => {
    expect(messages(valid({ title: "a".repeat(POLICY_TITLE_MAX_LENGTH) }), "title")).toEqual([]);
    expect(messages(valid({ title: "a".repeat(POLICY_TITLE_MAX_LENGTH + 1) }), "title")).toEqual([
      errors.tooLong,
    ]);
  });

  test("the owner role is required and bounded", () => {
    expect(messages(valid({ ownerRole: " " }), "ownerRole")).toContain(errors.ownerRoleRequired);
    expect(
      messages(valid({ ownerRole: "a".repeat(POLICY_OWNER_ROLE_MAX_LENGTH) }), "ownerRole")
    ).toEqual([]);
    expect(
      messages(valid({ ownerRole: "a".repeat(POLICY_OWNER_ROLE_MAX_LENGTH + 1) }), "ownerRole")
    ).toEqual([errors.tooLong]);
  });

  test("the body is required, also when it is only whitespace", () => {
    expect(messages(valid({ body: "" }), "body")).toContain(errors.bodyRequired);
    expect(messages(valid({ body: " \n\t " }), "body")).toContain(errors.bodyRequired);
  });

  test("the body may hold its maximum and no more", () => {
    expect(messages(valid({ body: "a".repeat(POLICY_BODY_MAX_LENGTH) }), "body")).toEqual([]);
    expect(messages(valid({ body: "a".repeat(POLICY_BODY_MAX_LENGTH + 1) }), "body")).toEqual([
      errors.tooLong,
    ]);
  });

  test("the body is kept as typed, without trimming", () => {
    const result = schema.safeParse(valid({ body: "  - item\n" }));
    expect(result.success && result.data.body).toBe("  - item\n");
  });
});

describe("policy form requests", () => {
  test("an edit starts from the loaded policy", () => {
    const defaults = policyFormDefaults(makePolicyDetail({ ownerRole: "CTO" }));
    expect(defaults.ownerRole).toBe("CTO");
    expect(defaults.controlIds).toEqual(["c-1"]);
    expect(defaults.body).toBe("# Access\n\n- Use MFA");
  });

  test("a save request carries the version the edit was based on", () => {
    const parsed = schema.parse(valid({ controlIds: ["c-1"] }));
    expect(policyFormToRequest(parsed)).toEqual({
      title: "Access control policy",
      ownerRole: "CISO",
      body: "# Access",
      controlIds: ["c-1"],
    });
    expect(policyFormToUpdateRequest(parsed, 4).version).toBe(4);
  });
});
