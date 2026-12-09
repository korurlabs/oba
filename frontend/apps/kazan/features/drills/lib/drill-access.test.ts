import { describe, expect, test } from "bun:test";
import type { UserMe } from "@oba/shared/features/users/schema";
import { isDrillsClosed } from "./drill-access";

function me(role: string | undefined): UserMe {
  return {
    defaultOrganizationId: "org-1",
    organizations: role ? [{ id: "org-1", name: "Org", role }] : [],
  } as unknown as UserMe;
}

describe("isDrillsClosed", () => {
  test("is closed for a guest of the organization", () => {
    expect(isDrillsClosed(me("GUEST"), "org-1")).toBe(true);
  });

  for (const role of ["OWNER", "ADMIN", "MEMBER"]) {
    test(`is open for a ${role}`, () => {
      expect(isDrillsClosed(me(role), "org-1")).toBe(false);
    });
  }

  test("is open while the user or the role is not known", () => {
    expect(isDrillsClosed(undefined, "org-1")).toBe(false);
    expect(isDrillsClosed(me("GUEST"), undefined)).toBe(false);
    expect(isDrillsClosed(me(undefined), "org-1")).toBe(false);
  });
});
