import { describe, expect, test } from "bun:test";
import type { UserMe, UserOrganization } from "@oba/shared/features/users/schema";
import { isChatClosed } from "./app-access-gate";

const organization = (id: string, apps?: UserOrganization["apps"]): UserOrganization => ({
  id,
  name: id,
  role: "MEMBER",
  organizationStatus: "ACTIVE",
  apps,
});

const me = (organizations: UserOrganization[]): UserMe =>
  ({
    id: "user-1",
    createdAt: "2026-01-01T00:00:00Z",
    updatedAt: "2026-01-01T00:00:00Z",
    email: "user@example.test",
    userStatus: "ACTIVE",
    profile: null,
    defaultOrganizationId: null,
    userPreferences: null,
    organizations,
  }) as UserMe;

describe("isChatClosed", () => {
  test("a membership that grants Chat is open", () => {
    expect(isChatClosed("org-1", me([organization("org-1", ["KAZAN", "CHAT"])]))).toBe(false);
  });

  test("a membership without Chat is closed", () => {
    expect(isChatClosed("org-1", me([organization("org-1", ["OTAK"])]))).toBe(true);
    expect(isChatClosed("org-1", me([organization("org-1")]))).toBe(true);
  });

  test("an unknown answer stays open, so the page renders and the API decides", () => {
    expect(isChatClosed(null, me([organization("org-1", ["OTAK"])]))).toBe(false);
    expect(isChatClosed("org-1", undefined)).toBe(false);
    expect(isChatClosed("org-2", me([organization("org-1", ["OTAK"])]))).toBe(false);
  });
});
