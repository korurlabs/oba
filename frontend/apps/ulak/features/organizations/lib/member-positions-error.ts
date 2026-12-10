import { isApiError } from "@oba/shared/api/axios";

/**
 * Where the positions dialog shows a refusal: on the positions field, or as
 * the dialog's own error when no field is at fault.
 */
export interface PositionsRefusal {
  target: "field" | "dialog";
  /** Key in the `organization` messages. */
  messageKey: string;
}

const FORBIDDEN: PositionsRefusal = {
  target: "dialog",
  messageKey: "members.positionsForbidden",
};

/**
 * The refusals of PUT /organizations/{organizationId}/members/{userId} that
 * the dialog shows itself. The four 403 codes are an agent caller, a
 * GUEST, a MEMBER and a caller outside the organization: only an OWNER or
 * ADMIN sets positions.
 */
const REFUSALS: Readonly<Record<string, PositionsRefusal>> = {
  // The list holds a position twice or more positions than exist.
  GEN_VAL_001: { target: "field", messageKey: "members.positionsInvalid" },
  // The member is an agent, which holds no position.
  AGT_VAL_001: { target: "dialog", messageKey: "members.positionsAgent" },
  // The API could not read the body, such as a position it does not know.
  GEN_API_001: { target: "dialog", messageKey: "members.positionsBadRequest" },
  AGT_SEC_002: FORBIDDEN,
  ORG_SEC_003: FORBIDDEN,
  GEN_SEC_003: FORBIDDEN,
  ORG_SEC_001: FORBIDDEN,
};

/** The codes the dialog shows, so the mutation hook skips its toast for them. */
export const POSITIONS_FORM_ERROR_CODES: readonly string[] = Object.keys(REFUSALS);

/**
 * How the dialog shows a failed save, or null when the hook's toast shows it:
 * a missing member, a server error or a lost connection.
 */
export function positionsRefusalOf(error: unknown): PositionsRefusal | null {
  if (!isApiError(error) || error.code === undefined) return null;
  return REFUSALS[error.code] ?? null;
}
