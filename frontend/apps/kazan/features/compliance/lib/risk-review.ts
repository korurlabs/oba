import { addMonthsToDateOnly, todayDateOnly } from "@oba/shared/lib/date-only";
import { dateOnlySchema } from "@oba/shared/lib/date-schemas";
import type { SelectOption } from "@oba/shared/features/form";
import {
  OrganizationMemberStatus,
  type OrganizationMember,
} from "@oba/shared/features/organizations/schemas";
import {
  RISK_REVIEW_INTERVAL_DEFAULT_MONTHS,
  type RiskReviewCreateRequest,
  type RiskReviewFormInput,
  type RiskReviewFormValues,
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

/**
 * The people a review can name: the active members of the organization the
 * risk belongs to, which the server also requires. A disabled member is left
 * out; a member without a name is shown by email.
 */
export function reviewerOptions(members: readonly OrganizationMember[]): SelectOption[] {
  const options: SelectOption[] = [];
  for (const member of members) {
    if (member.status !== OrganizationMemberStatus.ACTIVE) continue;
    const name = [member.firstName, member.lastName]
      .filter((part) => !!part?.trim())
      .join(" ")
      .trim();
    options.push({ value: member.userId, label: name || member.email });
  }
  return options;
}

/**
 * The form a review opens with: held today, by the member recording it when
 * known, with the next review the usual interval later and no outcome, so an
 * approval is always chosen.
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

/** A reviewer's name as the history shows it; the id when the member has no name. */
export function reviewerName(reviewer: RiskReviewer): string {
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
