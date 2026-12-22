import { describe, expect, test } from "bun:test";
import { emailPolicyFormSchema, EMAIL_DOMAINS_MAX } from "./index";

const schema = emailPolicyFormSchema((key) => key);

function issues(value: unknown): { path: string; message: string }[] {
  const result = schema.safeParse(value);
  return result.success
    ? []
    : result.error.issues.map((issue) => ({ path: issue.path.join("."), message: issue.message }));
}

describe("emailPolicyFormSchema", () => {
  test("no domains with ANY_DOMAIN is valid", () => {
    expect(issues({ allowedDomains: [], guestPolicy: "ANY_DOMAIN" })).toEqual([]);
  });

  test("domains with every guest policy are valid", () => {
    for (const guestPolicy of ["ANY_DOMAIN", "ALLOWED_DOMAINS", "NO_GUESTS"]) {
      expect(issues({ allowedDomains: ["korur.com", "fepatex.nl"], guestPolicy })).toEqual([]);
    }
  });

  test("a restricted guest policy without domains is refused on guestPolicy", () => {
    for (const guestPolicy of ["ALLOWED_DOMAINS", "NO_GUESTS"]) {
      expect(issues({ allowedDomains: [], guestPolicy })).toEqual([
        { path: "guestPolicy", message: "emailPolicy.guestPolicyNeedsDomains" },
      ]);
    }
  });

  test("a malformed domain is refused", () => {
    for (const bad of ["korur", "@korur.com", "Korur.com", "a b.com", "korur..com", "-a.com", "a@b.com"]) {
      const found = issues({ allowedDomains: [bad], guestPolicy: "ANY_DOMAIN" });
      expect(found.map((issue) => issue.message)).toContain("emailPolicy.domainFormat");
    }
  });

  test("a duplicate domain is refused", () => {
    expect(
      issues({ allowedDomains: ["korur.com", "korur.com"], guestPolicy: "ANY_DOMAIN" }).map(
        (issue) => issue.message,
      ),
    ).toEqual(["emailPolicy.domainDuplicate"]);
  });

  test("the maximum of domains passes and one more is refused", () => {
    const domains = (count: number) => Array.from({ length: count }, (_, i) => `d${i}.com`);
    expect(issues({ allowedDomains: domains(EMAIL_DOMAINS_MAX), guestPolicy: "ANY_DOMAIN" })).toEqual([]);
    expect(
      issues({ allowedDomains: domains(EMAIL_DOMAINS_MAX + 1), guestPolicy: "ANY_DOMAIN" }).map(
        (issue) => issue.message,
      ),
    ).toEqual(["emailPolicy.domainsMax"]);
  });

  test("an unknown guest policy is refused", () => {
    expect(issues({ allowedDomains: [], guestPolicy: "EVERYONE" }).length).toBeGreaterThan(0);
  });
});
