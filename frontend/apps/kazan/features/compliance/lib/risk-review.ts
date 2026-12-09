import { addMonthsToDateOnly, utcTodayDateOnly } from "@oba/shared/lib/date-only";
import {
  RISK_REVIEW_INTERVAL_DEFAULT_MONTHS,
  type RiskReviewCreateRequest,
  type RiskReviewFormInput,
  type RiskReviewFormValues,
  type RiskReviewer,
} from "../schemas";

/**
 * True when a risk's review is due: no review has set a next date yet, or
 * that date is before today. The day is the UTC calendar day, as the server
 * judges its overdue filter, so the badge and the filter always agree.
 */
export function isReviewOverdue(
  nextReviewAt: string | null,
  today: string = utcTodayDateOnly()
): boolean {
  return nextReviewAt === null || nextReviewAt < today;
}

/** The next review the dialog proposes for a review held on `reviewedOn`. */
export function defaultNextReviewAt(reviewedOn: string): string {
  return addMonthsToDateOnly(reviewedOn, RISK_REVIEW_INTERVAL_DEFAULT_MONTHS);
}

/**
 * The form a review opens with: held today, by the member recording it when
 * known, with the next review the usual interval later and no outcome, so an
 * approval is always chosen.
 */
export function riskReviewFormDefaults(
  currentUserId: string | null | undefined,
  today: string = utcTodayDateOnly()
): RiskReviewFormInput {
  return {
    reviewedOn: today,
    outcome: "",
    note: "",
    reviewerIds: currentUserId ? [currentUserId] : [],
    nextReviewAt: defaultNextReviewAt(today),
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
    nextReviewAt: values.nextReviewAt,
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
