import { z } from "zod";
import {
  MemberPositionSchema,
  organizationMemberSchema,
} from "@oba/shared/features/organizations/schemas";
import { userKindFieldsSchema } from "@oba/shared/features/users/schema";

// ── Response Schemas ────────────────────────────────────────────────

export const organizationUserResponseSchema = z.object({
  id: z.string(),
  email: z.string(),
  profile: z
    .object({
      firstName: z.string().nullish(),
      lastName: z.string().nullish(),
    })
    .nullish(),
});

/**
 * A row of GET /organizations/{organizationId}/members as Kazan reads it: the
 * shared member with the kind fields, so a picker of people can leave agents
 * out, and the positions the member holds, so a risk picker can leave an
 * internal auditor out.
 */
export const organizationMemberRowSchema = organizationMemberSchema.extend({
  ...userKindFieldsSchema.shape,
  positions: z.array(MemberPositionSchema),
});

// ── Inferred Types ──────────────────────────────────────────────────

export type OrganizationUser = z.infer<typeof organizationUserResponseSchema>;
export type OrganizationMemberRow = z.infer<typeof organizationMemberRowSchema>;
