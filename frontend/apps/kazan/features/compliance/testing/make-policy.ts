import type { PolicyDetailResponse, PolicyListResponse } from "../schemas";

/** A policy row for tests; the overrides turn it into any other. */
export function makePolicyRow(overrides: Partial<PolicyListResponse> = {}): PolicyListResponse {
  return {
    id: "policy-1",
    key: "KPOL-03",
    number: 3,
    title: "Access control policy",
    ownerRole: "CISO",
    reviewIntervalMonths: 12,
    lastReviewedOn: "2026-01-15",
    nextReviewOn: "2999-01-15",
    updatedById: null,
    updatedByFirstName: null,
    updatedByLastName: null,
    createdAt: "2026-01-15T08:30:00Z",
    updatedAt: "2026-01-15T08:30:00Z",
    ...overrides,
  } as PolicyListResponse;
}

/** A policy as read by id, with its text, controls and version. */
export function makePolicyDetail(
  overrides: Partial<PolicyDetailResponse> = {}
): PolicyDetailResponse {
  return {
    ...makePolicyRow(),
    body: "# Access\n\n- Use MFA",
    controls: [{ id: "c-1", key: "KCTL-01", name: "MFA on admin accounts", outcome: "PASS" }],
    controlIds: ["c-1"],
    createdById: null,
    createdByFirstName: null,
    createdByLastName: null,
    version: 4,
    ...overrides,
  } as PolicyDetailResponse;
}
