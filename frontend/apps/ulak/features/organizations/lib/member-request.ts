import type { MemberGithubLoginFormValues, MemberGithubLoginRequest } from "../schemas";

/** The body of a filled GitHub login form: the login trimmed, or null to remove it. */
export function toMemberGithubLoginRequest(
  values: MemberGithubLoginFormValues
): MemberGithubLoginRequest {
  const githubLogin = values.githubLogin.trim();
  return { githubLogin: githubLogin === "" ? null : githubLogin };
}
