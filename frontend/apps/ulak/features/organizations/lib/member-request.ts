import { MemberPositionSchema } from "@oba/shared/features/organizations/schemas";
import type {
  MemberGithubLoginFormValues,
  MemberGithubLoginRequest,
  MemberPositionsFormValues,
  OrganizationMemberUpdateRequest,
} from "../schemas";

/** The body of a filled GitHub login form: the login trimmed, or null to remove it. */
export function toMemberGithubLoginRequest(
  values: MemberGithubLoginFormValues
): MemberGithubLoginRequest {
  const githubLogin = values.githubLogin.trim();
  return { githubLogin: githubLogin === "" ? null : githubLogin };
}

/**
 * The body of a filled positions form: each picked position once, in the
 * order the backend lists them, so a saved list reads the same as the picker.
 * An empty list removes every position.
 */
export function toOrganizationMemberUpdateRequest(
  values: MemberPositionsFormValues
): OrganizationMemberUpdateRequest {
  const picked = new Set(values.positions);
  return { positions: MemberPositionSchema.options.filter((position) => picked.has(position)) };
}
