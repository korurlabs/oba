import {
  COMPLIANCE_SCORE_TREND_DAYS,
  type AssetListParams,
  type ControlStatus,
  type EvidenceListParams,
  type PolicyListParams,
  type RiskListParams,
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
 * its version and requirement links, which the list rows lack. `byKey` holds
 * the lookup of a control page by its exact key; it sits outside `lists`,
 * since a saved control is patched into the status lists by their status.
 * `byKeys` covers every such lookup, which a delete drops.
 */
export const CONTROL_KEYS = {
  all: ["compliance-controls"] as const,
  lists: () => [...CONTROL_KEYS.all, "list"] as const,
  list: (status?: ControlStatus) => [...CONTROL_KEYS.lists(), status ?? "ALL"] as const,
  byKeys: () => [...CONTROL_KEYS.all, "key"] as const,
  byKey: (key: string) => [...CONTROL_KEYS.byKeys(), key] as const,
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

/*
 * Assets and risks show each other (an asset lists its risks, a risk its
 * assets), so a write to either refreshes both roots. Evidence stands alone.
 * The list keys hold the whole request object; React Query hashes it by
 * value, and a missing filter is simply absent from it. `detail` holds one
 * item as read by id, with the version and link ids an edit is based on.
 */

export const ASSET_KEYS = {
  all: ["compliance-assets"] as const,
  lists: () => [...ASSET_KEYS.all, "list"] as const,
  list: (params: AssetListParams) => [...ASSET_KEYS.lists(), params] as const,
  detail: (assetId: string) => [...ASSET_KEYS.all, "detail", assetId] as const,
  supplierCandidates: () => [...ASSET_KEYS.all, "supplier-candidates"] as const,
};

export const RISK_KEYS = {
  all: ["compliance-risks"] as const,
  list: (params: RiskListParams) => [...RISK_KEYS.all, "list", params] as const,
  detail: (riskId: string) => [...RISK_KEYS.all, "detail", riskId] as const,
};

/**
 * Policies stand alone as well: a control page reads the policies of a
 * control through the same list, so no other root needs a refresh.
 */
export const POLICY_KEYS = {
  all: ["compliance-policies"] as const,
  list: (params: PolicyListParams) => [...POLICY_KEYS.all, "list", params] as const,
  detail: (policyId: string) => [...POLICY_KEYS.all, "detail", policyId] as const,
};

export const EVIDENCE_KEYS = {
  all: ["compliance-evidence"] as const,
  list: (params: EvidenceListParams) => [...EVIDENCE_KEYS.all, "list", params] as const,
  detail: (evidenceId: string) => [...EVIDENCE_KEYS.all, "detail", evidenceId] as const,
};

/**
 * The sync state of the discovery sources. A sync or a review changes the
 * counts of new and missing finds, so both refresh it with the assets.
 */
export const DISCOVERY_KEYS = {
  all: ["compliance-discovery"] as const,
  sources: () => [...DISCOVERY_KEYS.all, "sources"] as const,
};
