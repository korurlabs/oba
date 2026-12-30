import { z } from "zod";

import { personName, PlatformOrganizationRoleSchema } from "@/lib/identity/schemas";

// ── Enum Schemas ───────────────────────────────────────────────────
export const MemberStatusSchema = z.enum(["ACTIVE", "DISABLED"]);
export type MemberStatus = z.infer<typeof MemberStatusSchema>;
export const MemberStatus = MemberStatusSchema.enum;

// ── Response Schemas ────────────────────────────────────────────────
/**
 * A member of the organization as the platform lists it, with the name Skills
 * shows: the profile's first and last name, else the email.
 */
export const memberResponseSchema = z
  .object({
    /** The membership's id. */
    id: z.string(),
    userId: z.string(),
    email: z.string(),
    firstName: z.string().nullish(),
    lastName: z.string().nullish(),
    role: PlatformOrganizationRoleSchema,
    status: MemberStatusSchema,
  })
  .transform((member) => ({
    id: member.id,
    userId: member.userId,
    email: member.email,
    displayName: personName(member.firstName, member.lastName) ?? member.email,
    role: member.role,
    status: member.status,
  }));

/**
 * The apps an ACTIVE member of the organization may open, whatever the grant
 * that gives them. The apps are read as plain strings, so an app that Skills does
 * not know cannot break the parse. The shared `memberAppAccessSchema` is not
 * used because it also requires a role from a fixed list: Skills does not need
 * the role here, and one it does not know would refuse the whole list.
 */
export const appAccessResponseSchema = z.object({
  userId: z.string(),
  /** The first and last name, or the email of a member without a name. */
  fullName: z.string(),
  apps: z.array(z.string()),
});

// ── Inferred Types ──────────────────────────────────────────────────
export type AppAccessResponse = z.infer<typeof appAccessResponseSchema>;
export type MemberResponse = z.output<typeof memberResponseSchema>;
