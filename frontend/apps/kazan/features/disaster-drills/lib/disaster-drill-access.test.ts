import { describe, expect, test } from "bun:test";
import type { UserMe } from "@oba/shared/features/users/schema";
import { isDisasterDrillsClosed } from "./disaster-drill-access";

function me(role: string | undefined): UserMe {
  return {
    defaultOrganizationId: "org-1",
    organizations: role ? [{ id: "org-1", name: "Org", role }] : [],
  } as unknown as UserMe;
}

describe("isDisasterDrillsClosed", () => {
  test("is closed for a guest of the organization", () => {
    expect(isDisasterDrillsClosed(me("GUEST"), "org-1")).toBe(true);
  });

  for (const role of ["OWNER", "ADMIN", "MEMBER"]) {
    test(`is open for a ${role}`, () => {
      expect(isDisasterDrillsClosed(me(role), "org-1")).toBe(false);
    });
  }

  test("is open while the user or the role is not known", () => {
    expect(isDisasterDrillsClosed(undefined, "org-1")).toBe(false);
    expect(isDisasterDrillsClosed(me("GUEST"), undefined)).toBe(false);
    expect(isDisasterDrillsClosed(me(undefined), "org-1")).toBe(false);
  });
});
