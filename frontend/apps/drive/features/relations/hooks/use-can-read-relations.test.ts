import { describe, expect, test } from "bun:test";
import type { UserMe, UserOrganization } from "@oba/shared/features/users/schema";
import { canReadRelations } from "./use-can-read-relations";

const organization = (
  id: string,
  apps: UserOrganization["apps"],
  organizationStatus: UserOrganization["organizationStatus"] = "ACTIVE"
): UserOrganization => ({ id, name: id, role: "MEMBER", organizationStatus, apps });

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

describe("canReadRelations", () => {
  test("a membership that grants Otak reads relations", () => {
    expect(canReadRelations("org-1", me([organization("org-1", ["OTAK", "DRIVE"])]))).toBe(true);
  });

  test("a membership with Drive alone does not", () => {
    expect(canReadRelations("org-1", me([organization("org-1", ["DRIVE"])]))).toBe(false);
  });

  test("Otak in another organization does not count", () => {
    expect(
      canReadRelations(
        "org-1",
        me([organization("org-1", ["DRIVE"]), organization("org-2", ["OTAK", "DRIVE"])])
      )
    ).toBe(false);
  });

  test("a disabled organization does not count", () => {
    expect(
      canReadRelations("org-1", me([organization("org-1", ["OTAK", "DRIVE"], "DISABLED")]))
    ).toBe(false);
  });

  test("an unknown user or organization hides the relations", () => {
    expect(canReadRelations("org-1", undefined)).toBe(false);
    expect(canReadRelations(null, me([organization("org-1", ["OTAK"])]))).toBe(false);
  });
});
