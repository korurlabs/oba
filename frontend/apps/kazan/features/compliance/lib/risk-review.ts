import { addMonthsToDateOnly, todayDateOnly } from "@oba/shared/lib/date-only";
import { dateOnlySchema } from "@oba/shared/lib/date-schemas";
import type { SelectOption } from "@oba/shared/features/form";
import {
  MemberPosition,
  OrganizationMemberStatus,
  type OrganizationMember,
} from "@oba/shared/features/organizations/schemas";
import { isAgent } from "@/lib/agent-member";
import type { OrganizationMemberRow } from "@/features/users/schemas";
import {
  RISK_REVIEW_INTERVAL_DEFAULT_MONTHS,
  type RiskApprovalCreateRequest,
  type RiskApprovalFormInput,
  type RiskApprovalFormValues,
  type RiskApprover,
  type RiskReviewCreateRequest,
  type RiskReviewFormInput,
  type RiskReviewFormValues,
  type RiskOwner,
  type RiskReviewer,
} from "../schemas";
import { riskErrorKey, type RiskErrorKey } from "./register-errors";

/** The next review the dialog proposes for a review held on `reviewedOn`. */
export function defaultNextReviewOn(reviewedOn: string): string {
  return addMonthsToDateOnly(reviewedOn, RISK_REVIEW_INTERVAL_DEFAULT_MONTHS);
}

/**
 * The next review to propose once the review day is changed to `reviewedOn`,
 * or null to leave the field as it is. The proposal follows the review day
 * only while the field still holds the last proposal (`lastProposal`): a
 * date the user chose is never overwritten. A review day that is not a full
 * date yet proposes nothing.
 */
export function followedNextReviewOn(
  reviewedOn: string,
  nextReviewOn: string,
  lastProposal: string
): string | null {
  if (nextReviewOn !== lastProposal) return null;
  if (!dateOnlySchema.safeParse(reviewedOn).success) return null;
  const proposal = defaultNextReviewOn(reviewedOn);
  return proposal === nextReviewOn ? null : proposal;
}

/** A member as a picker shows it: by name, or by email when the member has none. */
function memberOption(member: OrganizationMember): SelectOption {
  const name = [member.firstName, member.lastName]
    .filter((part) => !!part?.trim())
    .join(" ")
    .trim();
  return { value: member.userId, label: name || member.email };
}

/**
 * The people a review can name, or a risk can be owned by: the active
 * members of the organization the risk belongs to who are persons, which the
 * server also requires. A disabled member and an agent are left out; a member
 * without a name is shown by email.
 */
export function reviewerOptions(members: readonly OrganizationMemberRow[]): SelectOption[] {
  const options: SelectOption[] = [];
  for (const member of members) {
    if (member.status !== OrganizationMemberStatus.ACTIVE) continue;
    if (isAgent(member)) continue;
    options.push(memberOption(member));
  }
  return options;
}

/**
 * The members who hold the internal auditor position. They neither own a
 * risk nor take part in a review that approves one: an internal auditor
 * judges the risk process and so stays independent of its decisions, which
 * the server also requires.
 */
export function internalAuditorIds(members: readonly OrganizationMemberRow[]): Set<string> {
  const ids = new Set<string>();
  for (const member of members) {
    if (member.positions.includes(MemberPosition.INTERNAL_AUDITOR)) ids.add(member.userId);
  }
  return ids;
}

/**
 * The people a risk can be owned by: the reviewer options, with every
 * internal auditor shown but not selectable, marked with `auditorLabel`, so
 * the reader sees why that person cannot be chosen.
 */
export function riskOwnerOptions(
  members: readonly OrganizationMemberRow[],
  auditorLabel: string
): SelectOption[] {
  const auditors = internalAuditorIds(members);
  return reviewerOptions(members).map((option) =>
    auditors.has(option.value) ? { ...option, disabled: true, disabledLabel: auditorLabel } : option
  );
}

/**
 * The owners the register filter offers: every member, a disabled one
 * included, since the risks a former member still owns must stay findable.
 */
export function ownerFilterOptions(members: readonly OrganizationMember[]): SelectOption[] {
  return members.map(memberOption);
}

/**
 * The form a review opens with: held today, by the member recording it when
 * known, with the next review the usual interval later and no outcome, so the
 * outcome is always chosen.
 */
export function riskReviewFormDefaults(
  currentUserId: string | null | undefined,
  today: string = todayDateOnly()
): RiskReviewFormInput {
  return {
    reviewedOn: today,
    outcome: "",
    note: "",
    reviewerIds: currentUserId ? [currentUserId] : [],
    nextReviewOn: defaultNextReviewOn(today),
  };
}

/** The review body, based on the risk copy at `version`. */
export function riskReviewFormToRequest(
  values: RiskReviewFormValues,
  version: number
): RiskReviewCreateRequest {
  return {
    reviewedOn: values.reviewedOn,
    outcome: values.outcome,
    note: values.note,
    reviewerIds: values.reviewerIds,
    nextReviewOn: values.nextReviewOn,
    version,
  };
}

/**
 * The form the owner's approval opens with: no note, and the next review the
 * usual interval after today, the day the server dates the approval.
 */
export function riskApprovalFormDefaults(today: string = todayDateOnly()): RiskApprovalFormInput {
  return { nextReviewOn: defaultNextReviewOn(today), note: "" };
}

/** The approval body, based on the risk copy at `version`; a blank note is left out. */
export function riskApprovalFormToRequest(
  values: RiskApprovalFormValues,
  version: number
): RiskApprovalCreateRequest {
  return {
    nextReviewOn: values.nextReviewOn,
    ...(values.note ? { note: values.note } : {}),
    version,
  };
}

/** A member's name as the register shows it; the id when the member has no name. */
export function reviewerName(reviewer: RiskReviewer | RiskOwner | RiskApprover): string {
  const name = [reviewer.firstName, reviewer.lastName]
    .filter((part): part is string => !!part?.trim())
    .join(" ")
    .trim();
  return name || reviewer.id;
}

/** The review field each field-specific refusal of a review belongs to. */
const REVIEW_FIELD_BY_ERROR: Partial<Record<RiskErrorKey, keyof RiskReviewFormInput>> = {
  reviewDateInFuture: "reviewedOn",
  nextReviewOutOfRange: "nextReviewOn",
  reviewerNotMember: "reviewerIds",
  reviewOutcomeReserved: "outcome",
};

/**
 * The field a refused review is marked on, with the `errors` key of its
 * message, or null when the refusal concerns no single field.
 */
export function reviewFieldError(
  error: unknown
): { field: keyof RiskReviewFormInput; key: RiskErrorKey } | null {
  const key = riskErrorKey(error);
  if (!key) return null;
  const field = REVIEW_FIELD_BY_ERROR[key];
  return field ? { field, key } : null;
}
