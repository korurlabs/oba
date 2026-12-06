import { describe, expect, test } from "bun:test";
import { INVITABLE_ROLE_OPTIONS, assignableMemberRoles } from "./member-roles";

const values = (options: { value: string }[]) => options.map((option) => option.value);

describe("assignableMemberRoles", () => {
  test("an OWNER may give every role, OWNER included", () => {
    expect(values(assignableMemberRoles("OWNER"))).toEqual(["OWNER", "ADMIN", "MEMBER", "GUEST"]);
  });

  test("an ADMIN, a lower role or an unknown role is never offered OWNER", () => {
    for (const role of ["ADMIN", "MEMBER", "GUEST", undefined] as const) {
      expect(values(assignableMemberRoles(role))).toEqual(["ADMIN", "MEMBER", "GUEST"]);
    }
  });
});

describe("INVITABLE_ROLE_OPTIONS", () => {
  test("an invitation never gives OWNER", () => {
    expect(values(INVITABLE_ROLE_OPTIONS)).toEqual(["ADMIN", "MEMBER", "GUEST"]);
  });
});
