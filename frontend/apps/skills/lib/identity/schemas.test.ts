import { describe, expect, test } from "bun:test";

import { hasRole, userMeResponseSchema } from "./schemas";

const KORUR = "org-korur";
describe("userMeResponseSchema", () => {
  test("reads the platform user into its name, default organization and memberships", () => {
    const parsed = userMeResponseSchema.parse({
      id: "u1",
      email: "dev@example.com",
      userStatus: "ACTIVE",
      profile: { firstName: "Ada", lastName: "Lovelace" },
      defaultOrganizationId: KORUR,
      organizations: [{ id: KORUR, name: "Korur", role: "OWNER", apps: ["KAZAN", "SKILLS"] }],
    });
    expect(parsed).toEqual({
      id: "u1",
      email: "dev@example.com",
      userStatus: "ACTIVE",
      displayName: "Ada Lovelace",
      defaultOrganizationId: KORUR,
      memberships: [{ organizationId: KORUR, name: "Korur", role: "OWNER" }],
      skillsWithheld: false,
    });
  });

  test("a user with no profile, default or organizations reads as empty", () => {
    const parsed = userMeResponseSchema.parse({ id: "u", email: "e", userStatus: "PENDING_ONBOARDING" });
    expect(parsed.displayName).toBeNull();
    expect(parsed.defaultOrganizationId).toBeNull();
    expect(parsed.memberships).toEqual([]);
  });

  test("a guest membership is left out, since Skills refuses a guest", () => {
    const parsed = userMeResponseSchema.parse({
      id: "u",
      email: "e",
      userStatus: "ACTIVE",
      organizations: [
        { id: "org-guest", name: "Guest", role: "GUEST" },
        { id: KORUR, name: "Korur", role: "MEMBER", apps: ["SKILLS"] },
      ],
    });
    expect(parsed.memberships).toEqual([{ organizationId: KORUR, name: "Korur", role: "MEMBER" }]);
  });

  test("refuses an unknown role and a missing user status", () => {
    expect(
      userMeResponseSchema.safeParse({
        id: "u",
        email: "e",
        userStatus: "ACTIVE",
        organizations: [{ id: KORUR, name: "Korur", role: "VIEWER" }],
      }).success
    ).toBe(false);
    expect(userMeResponseSchema.safeParse({ id: "u", email: "e" }).success).toBe(false);
  });

  test("refuses an unknown organization status", () => {
    expect(
      userMeResponseSchema.safeParse({
        id: "u",
        email: "e",
        userStatus: "ACTIVE",
        organizations: [{ id: KORUR, name: "Korur", role: "OWNER", organizationStatus: "ARCHIVED" }],
      }).success
    ).toBe(false);
  });
});

describe("userMeResponseSchema Skills access", () => {
  const parse = (organizations?: { id: string; name: string; role: string; organizationStatus?: string; apps?: string[] }[]) =>
    userMeResponseSchema.parse({ id: "u", email: "e", userStatus: "ACTIVE", organizations });

  test("drops a membership whose apps do not list SKILLS", () => {
    const parsed = parse([
      { id: "a", name: "A", role: "MEMBER", organizationStatus: "ACTIVE", apps: ["KAZAN"] },
      { id: "b", name: "B", role: "MEMBER", organizationStatus: "ACTIVE", apps: ["KAZAN", "SKILLS"] },
    ]);
    expect(parsed.memberships).toEqual([{ organizationId: "b", name: "B", role: "MEMBER" }]);
  });

  test("drops a membership without apps", () => {
    const parsed = parse([{ id: "a", name: "A", role: "OWNER", organizationStatus: "ACTIVE" }]);
    expect(parsed.memberships).toEqual([]);
  });

  test("an API without apps still parses", () => {
    expect(
      userMeResponseSchema.safeParse({
        id: "u",
        email: "e",
        userStatus: "ACTIVE",
        organizations: [{ id: "a", name: "A", role: "MEMBER" }],
      }).success
    ).toBe(true);
  });

  test("keeps an app string that Skills does not know", () => {
    const parsed = parse([{ id: "a", name: "A", role: "MEMBER", apps: ["KALKAN", "SKILLS"] }]);
    expect(parsed.memberships).toHaveLength(1);
  });

  test("skillsWithheld is true for a dropped non-GUEST membership", () => {
    for (const role of ["OWNER", "ADMIN", "MEMBER"]) {
      expect(
        parse([{ id: "a", name: "A", role, organizationStatus: "ACTIVE", apps: ["KAZAN"] }])
          .skillsWithheld
      ).toBe(true);
    }
  });

  test("skillsWithheld is true when apps is missing on an ACTIVE membership", () => {
    expect(parse([{ id: "a", name: "A", role: "MEMBER", organizationStatus: "ACTIVE" }]).skillsWithheld).toBe(true);
  });

  test("skillsWithheld is false for a GUEST, a DISABLED organization and a granted membership", () => {
    expect(parse([{ id: "a", name: "A", role: "GUEST", organizationStatus: "ACTIVE", apps: [] }]).skillsWithheld).toBe(false);
    expect(parse([{ id: "a", name: "A", role: "MEMBER", organizationStatus: "DISABLED", apps: [] }]).skillsWithheld).toBe(false);
    expect(parse([{ id: "a", name: "A", role: "MEMBER", organizationStatus: "ACTIVE", apps: ["SKILLS"] }]).skillsWithheld).toBe(false);
  });

  test("skillsWithheld is false without organizations", () => {
    expect(parse().skillsWithheld).toBe(false);
    expect(parse([]).skillsWithheld).toBe(false);
  });
});

describe("hasRole", () => {
  test("a role includes the rights of the roles below it", () => {
    expect(hasRole("OWNER", "ADMIN")).toBe(true);
    expect(hasRole("ADMIN", "ADMIN")).toBe(true);
    expect(hasRole("ADMIN", "OWNER")).toBe(false);
    expect(hasRole("MEMBER", "ADMIN")).toBe(false);
    expect(hasRole("MEMBER", "MEMBER")).toBe(true);
  });
});
