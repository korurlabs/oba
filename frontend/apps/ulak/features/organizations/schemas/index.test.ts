import { describe, expect, test } from "bun:test";
import {
  GITHUB_LOGIN_PATTERN,
  LEGAL_ENTITY_LIMITS,
  legalEntityFormSchema,
  legalEntityListItemSchema,
  memberGithubLoginFormSchema,
  memberPositionsFormSchema,
  organizationMemberUpdateRequestSchema,
  organizationMemberRowSchema,
} from "./index";

const schema = legalEntityFormSchema((key) => key);

const valid = {
  shortName: "Korur NL",
  legalName: "Korur B.V.",
  country: "NLD",
  registrationNumber: "",
  vatNumber: "",
  street: "",
  postalCode: "",
  city: "",
  governingLaw: "",
  court: "",
};

function messageOf(values: Record<string, string>, field: string): string | undefined {
  const result = schema.safeParse(values);
  return result.success
    ? undefined
    : result.error.issues.find((issue) => issue.path[0] === field)?.message;
}

describe("legalEntityFormSchema", () => {
  test("accepts the required fields with every optional field empty", () => {
    expect(schema.safeParse(valid).success).toBe(true);
  });

  test.each(["shortName", "legalName", "country"])("refuses a blank %s", (field) => {
    expect(messageOf({ ...valid, [field]: "   " }, field)).toBe(`legalEntities.${field}Required`);
  });

  test.each(Object.entries(LEGAL_ENTITY_LIMITS))(
    "refuses %s longer than %i characters, as the backend does",
    (field, max) => {
      const required = ["shortName", "legalName", "country"].includes(field);
      expect(messageOf({ ...valid, [field]: "x".repeat(max) }, field)).toBeUndefined();
      expect(messageOf({ ...valid, [field]: "x".repeat(max + 1) }, field)).toBe(
        `legalEntities.${field}MaxLength`
      );
      expect(required || messageOf({ ...valid, [field]: "" }, field) === undefined).toBe(true);
    }
  );

  test("checks the length of the trimmed value, which is what is sent", () => {
    expect(messageOf({ ...valid, country: "  NLD  " }, "country")).toBeUndefined();
  });
});

describe("legalEntityListItemSchema", () => {
  test("reads a list item with a null registration number", () => {
    const result = legalEntityListItemSchema.safeParse({
      id: "7d1f4a0e-6a3b-4c0e-9a55-2f0c1b8d9e10",
      shortName: "Korur NL",
      legalName: "Korur B.V.",
      country: "NLD",
      registrationNumber: null,
      updatedAt: "2026-11-21T09:00:00Z",
    });

    expect(result.success).toBe(true);
  });
});

describe("memberGithubLoginFormSchema", () => {
  const loginSchema = memberGithubLoginFormSchema((key) => key);

  function loginMessageOf(githubLogin: string): string | undefined {
    const result = loginSchema.safeParse({ githubLogin });
    return result.success ? undefined : result.error.issues[0]?.message;
  }

  test("uses the expression the API validates with", () => {
    expect(GITHUB_LOGIN_PATTERN.source).toBe("^[A-Za-z0-9](?:-?[A-Za-z0-9]){0,38}$");
  });

  test.each(["octocat", "Octo-Cat", "a", "1234", "mona-lisa-octo", "a-b-c-d"])(
    "accepts the GitHub username %s",
    (githubLogin) => {
      expect(loginMessageOf(githubLogin)).toBeUndefined();
    }
  );

  test("accepts 39 characters, with or without hyphens", () => {
    expect(loginMessageOf("a".repeat(39))).toBeUndefined();
    expect(loginMessageOf("a-".repeat(19) + "a")).toBeUndefined();
  });

  test("refuses 40 characters with the length message", () => {
    expect(loginMessageOf("a".repeat(40))).toBe("members.githubLoginMaxLength");
  });

  test.each(["-octocat", "octocat-", "-", "octo--cat", "mona-_acme"])(
    "refuses %s, with a hyphen first, last or doubled",
    (githubLogin) => {
      expect(loginMessageOf(githubLogin)).toBe("members.githubLoginFormat");
    }
  );

  test.each(["octo_acme", "acme_admin", "mona-lisa_acme", "_acme", "octocat_", "octo__acme"])(
    "refuses %s, which holds an underscore",
    (githubLogin) => {
      expect(loginMessageOf(githubLogin)).toBe("members.githubLoginFormat");
    }
  );

  test.each(["octo cat", "octo.cat", "octo@cat", "<script>", "\u00e7at"])(
    "refuses %s, which holds another character",
    (githubLogin) => {
      expect(loginMessageOf(githubLogin)).toBe("members.githubLoginFormat");
    }
  );

  test("accepts an empty login, which removes it", () => {
    expect(loginMessageOf("")).toBeUndefined();
    expect(loginMessageOf("   ")).toBeUndefined();
  });

  test("checks the trimmed login, which is what is sent", () => {
    expect(loginMessageOf("  octocat  ")).toBeUndefined();
  });
});

describe("organizationMemberRowSchema", () => {
  const row = {
    id: "7d1f4a0e-6a3b-4c0e-9a55-2f0c1b8d9e11",
    userId: "7d1f4a0e-6a3b-4c0e-9a55-2f0c1b8d9e12",
    firstName: "Ada",
    lastName: "Lovelace",
    email: "ada@example.com",
    role: "ADMIN",
    status: "ACTIVE",
    kind: "HUMAN",
    agentRole: null,
    agentFlow: null,
    agentProvider: null,
    positions: [],
  };

  test("reads a person with and without a GitHub login", () => {
    expect(organizationMemberRowSchema.safeParse({ ...row, githubLogin: "octocat" }).success).toBe(
      true
    );
    expect(organizationMemberRowSchema.safeParse({ ...row, githubLogin: null }).success).toBe(true);
  });

  test("reads a person with and without positions", () => {
    const person = { ...row, githubLogin: null };
    expect(
      organizationMemberRowSchema.safeParse({ ...person, positions: ["CTO", "CISO"] }).success
    ).toBe(true);
    expect(organizationMemberRowSchema.safeParse({ ...person, positions: [] }).success).toBe(true);
  });

  test("refuses a position outside the fixed list", () => {
    const person = { ...row, githubLogin: null };
    expect(organizationMemberRowSchema.safeParse({ ...person, positions: ["CHIEF"] }).success).toBe(
      false
    );
  });
});

describe("memberPositionsFormSchema", () => {
  test("accepts any of the fixed positions, or none", () => {
    expect(memberPositionsFormSchema.safeParse({ positions: ["DPO"] }).success).toBe(true);
    expect(memberPositionsFormSchema.safeParse({ positions: [] }).success).toBe(true);
  });

  test("refuses a free-text position", () => {
    expect(memberPositionsFormSchema.safeParse({ positions: ["Chief"] }).success).toBe(false);
  });

  test("the request holds at most every position once", () => {
    expect(organizationMemberUpdateRequestSchema.safeParse({ positions: [] }).success).toBe(true);
    expect(
      organizationMemberUpdateRequestSchema.safeParse({ positions: ["CEO", "CFO"] }).success
    ).toBe(true);
    expect(
      organizationMemberUpdateRequestSchema.safeParse({ positions: Array(18).fill("CEO") }).success
    ).toBe(false);
  });
});
