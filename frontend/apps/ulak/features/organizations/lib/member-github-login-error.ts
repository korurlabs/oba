import { isApiError } from "@oba/shared/api/axios";

/**
 * Where the GitHub login dialog shows a refusal: on the login field, or as
 * the dialog's own error when no field is at fault.
 */
export interface GithubLoginRefusal {
  target: "field" | "dialog";
  /** Key in the `organization` messages. */
  messageKey: string;
}

const FORBIDDEN: GithubLoginRefusal = {
  target: "dialog",
  messageKey: "members.githubLoginForbidden",
};

/**
 * The refusals of PATCH /organizations/{organizationId}/members/{userId}/github-login
 * that the dialog shows itself. The four 403 codes are an agent caller, a
 * GUEST, a MEMBER and a caller outside the organization: only an OWNER or
 * ADMIN sets a login.
 */
const REFUSALS: Readonly<Record<string, GithubLoginRefusal>> = {
  // Another live member of this organization holds the login, ignoring case.
  ORG_STA_007: { target: "field", messageKey: "members.githubLoginTaken" },
  // The login breaks GitHub's username format.
  GEN_VAL_001: { target: "field", messageKey: "members.githubLoginFormat" },
  // The API could not read the body.
  GEN_API_001: { target: "dialog", messageKey: "members.githubLoginBadRequest" },
  AGT_SEC_002: FORBIDDEN,
  ORG_SEC_003: FORBIDDEN,
  GEN_SEC_003: FORBIDDEN,
  ORG_SEC_001: FORBIDDEN,
};

/** The codes the dialog shows, so the mutation hook skips its toast for them. */
export const GITHUB_LOGIN_FORM_ERROR_CODES: readonly string[] = Object.keys(REFUSALS);

/**
 * How the dialog shows a failed save, or null when the hook's toast shows it:
 * a missing member, a server error or a lost connection.
 */
export function githubLoginRefusalOf(error: unknown): GithubLoginRefusal | null {
  if (!isApiError(error) || error.code === undefined) return null;
  return REFUSALS[error.code] ?? null;
}
