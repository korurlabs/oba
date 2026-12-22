import { isApiError } from "@oba/shared/api/axios";
import type { OrganizationRole } from "@oba/shared/features/organizations/schemas";
import { GuestEmailPolicy, type OrganizationEmailPolicy } from "../schemas";

/**
 * Why an address may not hold a role in the organization. Each value names a
 * message under `organization.emailPolicy.refusals`.
 */
export type EmailPolicyRefusal = "memberDomain" | "guestDomain" | "noGuests";

/** A domain as the API stores it: trimmed, lower case and without a leading "@". */
export function normalizeDomain(value: string): string {
  return value.trim().replace(/^@/, "").toLowerCase();
}

/**
 * The domain the API judges an address by: the text after the last "@", in
 * lower case, so an address with two "@" counts by its real domain and one
 * without "@" matches no domain.
 */
function emailDomainOf(email: string): string {
  const at = email.lastIndexOf("@");
  return at < 0 ? "" : email.slice(at + 1).toLowerCase();
}

/**
 * The API's rule for an address and a role: without domains everyone passes;
 * a MEMBER, ADMIN or OWNER needs a listed domain; a GUEST follows the guest
 * policy, and NO_GUESTS refuses a guest even on a listed domain. The dialog
 * checks before sending; the API stays the authority.
 */
export function emailPolicyRefusalOf(
  email: string,
  role: OrganizationRole,
  policy: OrganizationEmailPolicy,
): EmailPolicyRefusal | null {
  if (policy.allowedDomains.length === 0) return null;
  const listed = policy.allowedDomains.includes(emailDomainOf(email));
  if (role !== "GUEST") return listed ? null : "memberDomain";
  if (policy.guestPolicy === GuestEmailPolicy.NO_GUESTS) return "noGuests";
  if (policy.guestPolicy === GuestEmailPolicy.ALLOWED_DOMAINS && !listed) return "guestDomain";
  return null;
}

export function isEmailAllowedForRole(
  email: string,
  role: OrganizationRole,
  policy: OrganizationEmailPolicy,
): boolean {
  return emailPolicyRefusalOf(email, role, policy) === null;
}

/** The API's refusal codes for an address outside the rule. */
const REFUSAL_BY_CODE: Readonly<Record<string, EmailPolicyRefusal>> = {
  ORG_VAL_004: "memberDomain",
  ORG_VAL_005: "guestDomain",
  ORG_VAL_006: "noGuests",
};

/** The refusal an API error stands for, or null for any other failure. */
export function emailPolicyRefusalOfError(error: unknown): EmailPolicyRefusal | null {
  if (!isApiError(error) || error.code === undefined) return null;
  return REFUSAL_BY_CODE[error.code] ?? null;
}
