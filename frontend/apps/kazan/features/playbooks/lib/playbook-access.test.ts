import { describe, expect, test } from "bun:test";
import type { UserMe } from "@oba/shared/features/users/schema";
import { canWritePlaybooks, isPlaybooksClosed } from "./playbook-access";

function meWithRole(role: string): UserMe {
  return {
    defaultOrganizationId: "org-1",
    organizations: [{ id: "org-1", name: "Org", role }],
  } as unknown as UserMe;
}

describe("isPlaybooksClosed", () => {
  test("is closed for a guest", () => {
    expect(isPlaybooksClosed(meWithRole("GUEST"), "org-1")).toBe(true);
  });

  test("is open for an owner, an admin and a member", () => {
    for (const role of ["OWNER", "ADMIN", "MEMBER"]) {
      expect(isPlaybooksClosed(meWithRole(role), "org-1")).toBe(false);
    }
  });

  test("is open while the user or the organization is unknown, so the API decides", () => {
    expect(isPlaybooksClosed(undefined, "org-1")).toBe(false);
    expect(isPlaybooksClosed(null, "org-1")).toBe(false);
    expect(isPlaybooksClosed(meWithRole("GUEST"), null)).toBe(false);
    expect(isPlaybooksClosed(meWithRole("GUEST"), "org-2")).toBe(false);
  });
});

describe("canWritePlaybooks", () => {
  test("lets an owner and an admin of the default organization write", () => {
    expect(canWritePlaybooks(meWithRole("OWNER"))).toBe(true);
    expect(canWritePlaybooks(meWithRole("ADMIN"))).toBe(true);
  });

  test("keeps a member, a guest and an unknown user to reading", () => {
    expect(canWritePlaybooks(meWithRole("MEMBER"))).toBe(false);
    expect(canWritePlaybooks(meWithRole("GUEST"))).toBe(false);
    expect(canWritePlaybooks(undefined)).toBe(false);
  });
});
