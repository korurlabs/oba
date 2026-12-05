import { COMPLIANCE_SCORE_TREND_DAYS, type ControlStatus } from "../schemas";

/*
 * Query keys of the compliance pages. Kept out of the "use client" hook files
 * so the pages can prefetch under the exact keys the hooks read; imported
 * from a client module, every export would become a client reference that the
 * server cannot call.
 *
 * Score and controls have separate roots: a status change touches only the
 * control list, while every other control write also moves the score and trend.
 */

export const COMPLIANCE_SCORE_KEYS = {
  all: ["compliance-score"] as const,
  current: () => [...COMPLIANCE_SCORE_KEYS.all, "current"] as const,
  trend: (days: number = COMPLIANCE_SCORE_TREND_DAYS) =>
    [...COMPLIANCE_SCORE_KEYS.all, "trend", days] as const,
};

/** The list key spells "no filter" as `ALL`, so a prefetch and the hook agree on it. */
export const CONTROL_KEYS = {
  all: ["compliance-controls"] as const,
  list: (status?: ControlStatus) => [...CONTROL_KEYS.all, "list", status ?? "ALL"] as const,
};
