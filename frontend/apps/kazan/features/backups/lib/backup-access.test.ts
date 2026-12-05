import { describe, expect, test } from "bun:test";
import type { UserMe } from "@oba/shared/features/users/schema";
import { isBackupsClosed } from "./backup-access";

function meWithRole(role: string): UserMe {
  return { organizations: [{ id: "org-1", name: "Org", role }] } as unknown as UserMe;
}

describe("isBackupsClosed", () => {
  test("is closed for a guest", () => {
    expect(isBackupsClosed(meWithRole("GUEST"), "org-1")).toBe(true);
  });

  test("is open for an owner, an admin and a member", () => {
    for (const role of ["OWNER", "ADMIN", "MEMBER"]) {
      expect(isBackupsClosed(meWithRole(role), "org-1")).toBe(false);
    }
  });

  test("is open while the user or the organization is unknown, so the API decides", () => {
    expect(isBackupsClosed(undefined, "org-1")).toBe(false);
    expect(isBackupsClosed(null, "org-1")).toBe(false);
    expect(isBackupsClosed(meWithRole("GUEST"), null)).toBe(false);
    expect(isBackupsClosed(meWithRole("GUEST"), undefined)).toBe(false);
  });

  test("is open when the organization is not among the memberships", () => {
    expect(isBackupsClosed(meWithRole("GUEST"), "org-2")).toBe(false);
    expect(isBackupsClosed({} as unknown as UserMe, "org-1")).toBe(false);
  });
});
