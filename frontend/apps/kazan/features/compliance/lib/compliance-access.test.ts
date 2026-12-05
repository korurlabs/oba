import { describe, expect, test } from "bun:test";
import type { UserMe } from "@oba/shared/features/users/schema";
import { isComplianceClosed } from "./compliance-access";

function meWithRole(role: string): UserMe {
  return {
    defaultOrganizationId: "org-1",
    organizations: [{ id: "org-1", name: "Org", role }],
  } as unknown as UserMe;
}

describe("isComplianceClosed", () => {
  test.each(["OWNER", "ADMIN", "MEMBER"])("is false for a %s", (role) => {
    expect(isComplianceClosed(meWithRole(role), "org-1")).toBe(false);
  });

  test("is true for a GUEST", () => {
    expect(isComplianceClosed(meWithRole("GUEST"), "org-1")).toBe(true);
  });

  test("leaves the decision to the API when the user, the organization or the membership is unknown", () => {
    expect(isComplianceClosed(undefined, "org-1")).toBe(false);
    expect(isComplianceClosed(meWithRole("GUEST"), null)).toBe(false);
    expect(isComplianceClosed(meWithRole("GUEST"), "org-2")).toBe(false);
  });
});
