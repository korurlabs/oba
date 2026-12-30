import { z } from "zod";

// ── Enum Schemas ───────────────────────────────────────────────────
/** The roles Skills grants rights to; a platform GUEST gets no Skills access. */
export const OrganizationRoleSchema = z.enum(["OWNER", "ADMIN", "MEMBER"]);
export type OrganizationRole = z.infer<typeof OrganizationRoleSchema>;
export const OrganizationRole = OrganizationRoleSchema.enum;

/** Every role a platform membership may hold. */
export const PlatformOrganizationRoleSchema = z.enum(["OWNER", "ADMIN", "MEMBER", "GUEST"]);
export type PlatformOrganizationRole = z.infer<typeof PlatformOrganizationRoleSchema>;
export const PlatformOrganizationRole = PlatformOrganizationRoleSchema.enum;

export const UserStatusSchema = z.enum(["PENDING_ONBOARDING", "ACTIVE", "DISABLED"]);
export type UserStatus = z.infer<typeof UserStatusSchema>;
export const UserStatus = UserStatusSchema.enum;

export const OrganizationStatusSchema = z.enum(["ACTIVE", "DISABLED"]);
export type OrganizationStatus = z.infer<typeof OrganizationStatusSchema>;
export const OrganizationStatus = OrganizationStatusSchema.enum;

// ── Response Schemas ────────────────────────────────────────────────
export const membershipResponseSchema = z.object({
  organizationId: z.string(),
  name: z.string(),
  role: OrganizationRoleSchema,
});

/** The app value that stands for Skills wherever the platform lists the apps someone may open. */
export const SKILLS_APP = "SKILLS";

/**
 * An organization of the platform user, as `/users/me` lists it. The status is
 * optional so that Skills still reads an API that does not send it yet; a missing
 * status counts as not ACTIVE. `apps` lists the apps the user may open there.
 * It is read as plain strings, so an app that Skills does not know cannot break
 * the parse, and it is optional for the same reason as the status: a missing
 * list counts as no Skills.
 */
const platformOrganizationSchema = z.object({
  id: z.string(),
  name: z.string(),
  role: PlatformOrganizationRoleSchema,
  organizationStatus: OrganizationStatusSchema.optional(),
  apps: z.array(z.string()).optional(),
});

type PlatformOrganization = z.infer<typeof platformOrganizationSchema>;

/** Whether the user may open Skills in the organization: its `apps` must list Skills. */
function opensSkills(organization: PlatformOrganization): boolean {
  return organization.apps?.includes(SKILLS_APP) ?? false;
}

/**
 * Whether Skills is closed to a member who would otherwise open it: a role Skills
 * accepts in an organization that is not disabled, but no Skills grant. A guest
 * never opens Skills, and a disabled organization lists no app, so neither counts
 * as a withheld grant.
 */
function isSkillsWithheld(organization: PlatformOrganization): boolean {
  return (
    organization.role !== PlatformOrganizationRole.GUEST &&
    organization.organizationStatus !== OrganizationStatus.DISABLED &&
    !opensSkills(organization)
  );
}

const platformProfileSchema = z.object({
  firstName: z.string().nullish(),
  lastName: z.string().nullish(),
});

/** The first and last name of a profile, or null when it holds neither. */
export function personName(
  firstName: string | null | undefined,
  lastName: string | null | undefined
): string | null {
  const name = [firstName, lastName]
    .map((part: string | null | undefined) => part?.trim() ?? "")
    .filter((part: string) => part !== "")
    .join(" ");
  return name === "" ? null : name;
}

/**
 * The platform's `/users/me` answer, read into what Skills needs: the user, its
 * default organization and the organizations Skills may open. A GUEST
 * membership is left out, since Skills refuses a guest, and so is a membership
 * whose `apps` does not list Skills, since the API refuses it there.
 * `skillsWithheld` tells that a member was left out only for a missing Skills
 * grant, so the gate can say that an owner or admin grants it.
 */
export const userMeResponseSchema = z
  .object({
    id: z.string(),
    email: z.string(),
    userStatus: UserStatusSchema,
    profile: platformProfileSchema.nullish(),
    defaultOrganizationId: z.string().nullish(),
    organizations: z.array(platformOrganizationSchema).nullish(),
  })
  .transform((me) => ({
    id: me.id,
    email: me.email,
    userStatus: me.userStatus,
    displayName: personName(me.profile?.firstName, me.profile?.lastName),
    defaultOrganizationId: me.defaultOrganizationId ?? null,
    memberships: (me.organizations ?? []).flatMap((organization) =>
      organization.role === PlatformOrganizationRole.GUEST || !opensSkills(organization)
        ? []
        : [{ organizationId: organization.id, name: organization.name, role: organization.role }]
    ),
    skillsWithheld: (me.organizations ?? []).some(isSkillsWithheld),
  }));

// ── Inferred Types ──────────────────────────────────────────────────
export type MembershipResponse = z.infer<typeof membershipResponseSchema>;
export type UserMeResponse = z.output<typeof userMeResponseSchema>;

/** Rank of each role, so a control can ask for "at least ADMIN". */
const ROLE_LEVEL: Readonly<Record<OrganizationRole, number>> = { OWNER: 3, ADMIN: 2, MEMBER: 1 };

/** Whether a role includes the rights of another, as the server's role check decides it. */
export function hasRole(role: OrganizationRole, required: OrganizationRole): boolean {
  return ROLE_LEVEL[role] >= ROLE_LEVEL[required];
}
