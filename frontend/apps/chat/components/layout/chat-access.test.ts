import { describe, expect, test } from "bun:test";
import type { UserMe, UserOrganization } from "@oba/shared/features/users/schema";
import { chatAccessOf } from "./chat-access";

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

describe("chatAccessOf", () => {
  test("a membership that grants Chat is open", () => {
    expect(chatAccessOf("org-1", me([organization("org-1", ["KAZAN", "CHAT"])])).status).toBe("open");
  });

  test("a membership without Chat is closed, and the answer names the organization", () => {
    const otakOnly = organization("org-1", ["OTAK"]);
    expect(chatAccessOf("org-1", me([otakOnly]))).toEqual({ status: "closed", organization: otakOnly });
    expect(chatAccessOf("org-1", me([organization("org-1")])).status).toBe("closed");
  });

  test("without a selected organization there is no Chat to open", () => {
    expect(chatAccessOf(null, me([organization("org-1", ["CHAT"])])).status).toBe("noOrganization");
  });

  test("a selected organization outside the memberships stays open, and the API decides", () => {
    expect(chatAccessOf("org-2", me([organization("org-1", ["OTAK"])])).status).toBe("open");
  });
});
