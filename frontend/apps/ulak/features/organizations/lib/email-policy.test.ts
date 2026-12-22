import { describe, expect, test } from "bun:test";
import { ApiError } from "@oba/shared/api/axios";
import type { OrganizationEmailPolicy } from "../schemas";
import {
  emailPolicyRefusalOf,
  emailPolicyRefusalOfError,
  isEmailAllowedForRole,
  normalizeDomain,
} from "./email-policy";

// The cases mirror the backend validator matrix, so the pre-check and the API agree.
const policy = (
  guestPolicy: OrganizationEmailPolicy["guestPolicy"],
  allowedDomains: string[] = ["korur.com", "fepatex.nl"],
): OrganizationEmailPolicy => ({ allowedDomains, guestPolicy });

describe("isEmailAllowedForRole", () => {
  test("without domains every address and role passes, whatever the guest policy", () => {
    for (const role of ["OWNER", "ADMIN", "MEMBER", "GUEST"] as const) {
      expect(isEmailAllowedForRole("x@gmail.com", role, policy("ANY_DOMAIN", []))).toBe(true);
    }
  });

  test("a MEMBER, ADMIN or OWNER on a listed domain passes", () => {
    for (const role of ["OWNER", "ADMIN", "MEMBER"] as const) {
      expect(isEmailAllowedForRole("a@korur.com", role, policy("ANY_DOMAIN"))).toBe(true);
      expect(isEmailAllowedForRole("a@fepatex.nl", role, policy("NO_GUESTS"))).toBe(true);
    }
  });

  test("a MEMBER, ADMIN or OWNER outside the list is refused as memberDomain", () => {
    for (const role of ["OWNER", "ADMIN", "MEMBER"] as const) {
      expect(emailPolicyRefusalOf("a@gmail.com", role, policy("ANY_DOMAIN"))).toBe("memberDomain");
    }
  });

  test("a subdomain of a listed domain is not listed", () => {
    expect(emailPolicyRefusalOf("a@mail.korur.com", "MEMBER", policy("ANY_DOMAIN"))).toBe(
      "memberDomain",
    );
  });

  test("a GUEST under ANY_DOMAIN passes on any domain", () => {
    expect(isEmailAllowedForRole("g@gmail.com", "GUEST", policy("ANY_DOMAIN"))).toBe(true);
  });

  test("a GUEST under ALLOWED_DOMAINS passes inside and is refused outside as guestDomain", () => {
    expect(isEmailAllowedForRole("g@korur.com", "GUEST", policy("ALLOWED_DOMAINS"))).toBe(true);
    expect(emailPolicyRefusalOf("g@gmail.com", "GUEST", policy("ALLOWED_DOMAINS"))).toBe(
      "guestDomain",
    );
  });

  test("a GUEST under NO_GUESTS is refused as noGuests, even on a listed domain", () => {
    expect(emailPolicyRefusalOf("g@korur.com", "GUEST", policy("NO_GUESTS"))).toBe("noGuests");
    expect(emailPolicyRefusalOf("g@gmail.com", "GUEST", policy("NO_GUESTS"))).toBe("noGuests");
  });

  test("an upper-case address is judged by its lower-case domain", () => {
    expect(isEmailAllowedForRole("A@KORUR.COM", "MEMBER", policy("ANY_DOMAIN"))).toBe(true);
    expect(isEmailAllowedForRole("G@Fepatex.NL", "GUEST", policy("ALLOWED_DOMAINS"))).toBe(true);
  });

  test("an address with two @ is judged by the text after the last one", () => {
    expect(isEmailAllowedForRole("a@gmail.com@korur.com", "MEMBER", policy("ANY_DOMAIN"))).toBe(
      true,
    );
    expect(isEmailAllowedForRole("a@korur.com@gmail.com", "MEMBER", policy("ANY_DOMAIN"))).toBe(
      false,
    );
  });

  test("an address without @ matches no domain", () => {
    expect(emailPolicyRefusalOf("korur.com", "MEMBER", policy("ANY_DOMAIN"))).toBe("memberDomain");
  });
});

describe("normalizeDomain", () => {
  test("trims, drops one leading @ and lower-cases", () => {
    expect(normalizeDomain("  @Korur.COM ")).toBe("korur.com");
    expect(normalizeDomain("fepatex.nl")).toBe("fepatex.nl");
  });
});

describe("emailPolicyRefusalOfError", () => {
  test("maps the three refusal codes", () => {
    const refusal = (code: string) =>
      emailPolicyRefusalOfError(new ApiError("refused", { status: 422, code }));
    expect(refusal("ORG_VAL_004")).toBe("memberDomain");
    expect(refusal("ORG_VAL_005")).toBe("guestDomain");
    expect(refusal("ORG_VAL_006")).toBe("noGuests");
  });

  test("any other error, an ApiError without a code or a non-API error maps to null", () => {
    expect(emailPolicyRefusalOfError(new ApiError("x", { status: 500, code: "GEN_API_002" }))).toBeNull();
    expect(emailPolicyRefusalOfError(new ApiError("x", { status: 500 }))).toBeNull();
    expect(emailPolicyRefusalOfError(new Error("boom"))).toBeNull();
    expect(emailPolicyRefusalOfError(undefined)).toBeNull();
  });
});
