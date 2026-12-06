import {
  COMPLIANCE_SCORE_TREND_DAYS,
  type ControlStatus,
  type RequirementListParams,
} from "../schemas";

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

/**
 * The list key spells "no filter" as `ALL`, so a prefetch and the hook agree
 * on it. `lists` covers every status filter; `detail` holds one control with
 * its version and requirement links, which the list rows lack.
 */
export const CONTROL_KEYS = {
  all: ["compliance-controls"] as const,
  lists: () => [...CONTROL_KEYS.all, "list"] as const,
  list: (status?: ControlStatus) => [...CONTROL_KEYS.lists(), status ?? "ALL"] as const,
  detail: (controlId: string) => [...CONTROL_KEYS.all, "detail", controlId] as const,
};

/*
 * Frameworks carry the readiness, requirements the Statement of
 * Applicability rows. An applicability change moves both, so it refreshes
 * both roots; neither touches the score.
 */

export const FRAMEWORK_KEYS = {
  all: ["compliance-frameworks"] as const,
  byKey: (key: string) => [...FRAMEWORK_KEYS.all, "key", key] as const,
};

/**
 * The list key holds the request itself; the page and the hook both build it
 * with `toRequirementListParams`, which leaves empty filters out, so a
 * prefetch and the hook agree on it.
 */
export const REQUIREMENT_KEYS = {
  all: ["compliance-requirements"] as const,
  list: (params: RequirementListParams) => [...REQUIREMENT_KEYS.all, "list", params] as const,
};
