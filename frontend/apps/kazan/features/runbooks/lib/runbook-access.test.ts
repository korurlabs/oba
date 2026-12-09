import { describe, expect, test } from "bun:test";
import type { UserMe } from "@oba/shared/features/users/schema";
import { canWriteRunbooks, isRunbooksClosed } from "./runbook-access";

function meWithRole(role: string): UserMe {
  return {
    defaultOrganizationId: "org-1",
    organizations: [{ id: "org-1", name: "Org", role }],
  } as unknown as UserMe;
}

describe("isRunbooksClosed", () => {
  test("is closed for a guest", () => {
    expect(isRunbooksClosed(meWithRole("GUEST"), "org-1")).toBe(true);
  });

  test("is open for an owner, an admin and a member", () => {
    for (const role of ["OWNER", "ADMIN", "MEMBER"]) {
      expect(isRunbooksClosed(meWithRole(role), "org-1")).toBe(false);
    }
  });

  test("is open while the user or the organization is unknown, so the API decides", () => {
    expect(isRunbooksClosed(undefined, "org-1")).toBe(false);
    expect(isRunbooksClosed(null, "org-1")).toBe(false);
    expect(isRunbooksClosed(meWithRole("GUEST"), null)).toBe(false);
    expect(isRunbooksClosed(meWithRole("GUEST"), "org-2")).toBe(false);
  });
});

describe("canWriteRunbooks", () => {
  test("lets an owner and an admin of the default organization write", () => {
    expect(canWriteRunbooks(meWithRole("OWNER"))).toBe(true);
    expect(canWriteRunbooks(meWithRole("ADMIN"))).toBe(true);
  });

  test("keeps a member, a guest and an unknown user to reading", () => {
    expect(canWriteRunbooks(meWithRole("MEMBER"))).toBe(false);
    expect(canWriteRunbooks(meWithRole("GUEST"))).toBe(false);
    expect(canWriteRunbooks(undefined)).toBe(false);
  });
});
