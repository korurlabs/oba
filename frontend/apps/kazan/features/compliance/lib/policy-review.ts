/**
 * Today as the server counts it for policy reviews: the UTC calendar day, not
 * the viewer's, so the "review due" mark in a row agrees with the "review
 * due" filter the server applies.
 */
export function utcTodayDateOnly(now: Date = new Date()): string {
  return now.toISOString().slice(0, 10);
}

/**
 * True when the policy's next review is on or before `today`. Both are
 * `YYYY-MM-DD` days, which compare correctly as text.
 */
export function isPolicyReviewDue(
  nextReviewOn: string,
  today: string = utcTodayDateOnly()
): boolean {
  return nextReviewOn <= today;
}
