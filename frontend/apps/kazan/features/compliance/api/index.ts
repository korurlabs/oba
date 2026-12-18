import { api } from "@/lib/api/client";
import { API_ROUTES } from "@/lib/api-routes";
import { filterEmptyValues } from "@/lib/filter-utils";
import type { ApiResponse } from "@oba/shared/schema";
import type {
  ApplicabilityUpdateRequest,
  AssetDetailResponse,
  AssetListResponse,
  AssetListParams,
  AssetCreateRequest,
  AssetUpdateRequest,
  AssetReviewRequest,
  AssetSupplier,
  DiscoverySourceResponse,
  EvidenceDetailResponse,
  EvidenceListResponse,
  EvidenceListParams,
  EvidenceCreateRequest,
  EvidenceUpdateRequest,
  RiskDetailResponse,
  RiskListResponse,
  RiskListParams,
  RiskApprovalCreateRequest,
  RiskCreateRequest,
  RiskReviewCreateRequest,
  RiskUpdateRequest,
  PolicyDetailResponse,
  PolicyListResponse,
  PolicyListParams,
  PolicyCreateRequest,
  PolicyUpdateRequest,
  FrameworkListResponse,
  RequirementDetailResponse,
  RequirementListResponse,
  FrameworkListParams,
  RequirementListParams,
  ControlDetailResponse,
  ControlListResponse,
  ControlListParams,
  ControlCreateRequest,
  ControlOutcomeUpdateRequest,
  ControlStatusUpdateRequest,
  ControlUpdateRequest,
  ComplianceScoreResponse,
  ComplianceScoreTrendPointResponse,
} from "../schemas";

export async function getComplianceScore() {
  const res = await api.get<ApiResponse<ComplianceScoreResponse>>(API_ROUTES.compliance.current);
  return res.data;
}

export async function getComplianceScoreTrend(days: number) {
  const res = await api.get<ApiResponse<ComplianceScoreTrendPointResponse[]>>(
    API_ROUTES.compliance.trend,
    {
      params: { days },
    }
  );
  return res.data;
}

export async function listControls(params?: ControlListParams) {
  const res = await api.get<ApiResponse<ControlListResponse[]>>(API_ROUTES.compliance.controls, {
    params: filterEmptyValues(params),
  });
  return res.data;
}

/**
 * One control with its version and requirement links, which the list rows
 * lack; every write of an existing control is based on it. 404
 * `KAZ_NOT_020` when the control is gone.
 */
export async function getControl(controlId: string) {
  const res = await api.get<ApiResponse<ControlDetailResponse>>(
    API_ROUTES.compliance.controlDetail(controlId)
  );
  return res.data;
}

export async function createControl(data: ControlCreateRequest) {
  const res = await api.post<ApiResponse<ControlDetailResponse>>(
    API_ROUTES.compliance.controls,
    data
  );
  return res.data;
}

/**
 * Replaces the control's fields and its full set of requirement links in one
 * write. 409 `KAZ_STA_031` when `data.version` is not the stored version;
 * nothing is written then.
 */
export async function updateControl(controlId: string, data: ControlUpdateRequest) {
  const res = await api.put<ApiResponse<ControlDetailResponse>>(
    API_ROUTES.compliance.controlDetail(controlId),
    data
  );
  return res.data;
}

export async function setControlOutcome(controlId: string, data: ControlOutcomeUpdateRequest) {
  const res = await api.put<ApiResponse<ControlDetailResponse>>(
    API_ROUTES.compliance.controlOutcome(controlId),
    data
  );
  return res.data;
}

export async function setControlStatus(controlId: string, data: ControlStatusUpdateRequest) {
  const res = await api.put<ApiResponse<ControlDetailResponse>>(
    API_ROUTES.compliance.controlStatus(controlId),
    data
  );
  return res.data;
}

export async function deleteControl(controlId: string): Promise<void> {
  await api.delete(API_ROUTES.compliance.controlDetail(controlId));
}

/** The frameworks, each with the organization's readiness; `key` narrows them to 0 or 1. */
export async function listFrameworks(params?: FrameworkListParams) {
  const res = await api.get<ApiResponse<FrameworkListResponse[]>>(
    API_ROUTES.compliance.frameworks,
    {
      params: filterEmptyValues(params) ?? {},
    }
  );
  return res.data;
}

/** The Statement of Applicability rows of one framework, in the order asked for. */
export async function listRequirements(params: RequirementListParams) {
  const res = await api.get<ApiResponse<RequirementListResponse[]>>(
    API_ROUTES.compliance.requirements,
    { params: filterEmptyValues(params) ?? {} }
  );
  return res.data;
}

/** Sets whether a requirement applies; the server answers with the recomputed row. */
export async function setRequirementApplicability(
  requirementId: string,
  data: ApplicabilityUpdateRequest
) {
  const res = await api.put<ApiResponse<RequirementDetailResponse>>(
    API_ROUTES.compliance.requirementApplicability(requirementId),
    data
  );
  return res.data;
}

// ── Assets ──────────────────────────────────────────────────────────

/**
 * One page of the organization's assets, filtered and sorted on the server;
 * the totals are in `pagination`. A page past the end has no rows.
 */
export async function listAssets(params: AssetListParams) {
  const res = await api.get<ApiResponse<AssetListResponse[]>>(API_ROUTES.compliance.assets, {
    params: filterEmptyValues(params) ?? {},
  });
  return res.data;
}

/** One asset; 404 `KAZ_NOT_027` when it is gone. */
export async function getAsset(assetId: string) {
  const res = await api.get<ApiResponse<AssetDetailResponse>>(
    API_ROUTES.compliance.assetDetail(assetId)
  );
  return res.data;
}

export async function createAsset(data: AssetCreateRequest) {
  const res = await api.post<ApiResponse<AssetDetailResponse>>(API_ROUTES.compliance.assets, data);
  return res.data;
}

/** 409 `KAZ_STA_032` when `data.version` is not the stored version; nothing is written then. */
export async function updateAsset(assetId: string, data: AssetUpdateRequest) {
  const res = await api.put<ApiResponse<AssetDetailResponse>>(
    API_ROUTES.compliance.assetDetail(assetId),
    data
  );
  return res.data;
}

export async function deleteAsset(assetId: string): Promise<void> {
  await api.delete(API_ROUTES.compliance.assetDetail(assetId));
}

/** Every supplier relation of the organization in Otak, by name; not paged. */
export async function listAssetSupplierCandidates() {
  const res = await api.get<ApiResponse<AssetSupplier[]>>(
    API_ROUTES.compliance.assetSupplierCandidates
  );
  return res.data;
}

// ── Discovery ───────────────────────────────────────────────────────

/**
 * Reviews discovered assets, all or nothing; answers the reviewed rows with
 * their new versions. 409 `KAZ_STA_032` when an item's version is not the
 * stored one; nothing is written then.
 */
export async function reviewAssets(data: AssetReviewRequest) {
  const res = await api.put<ApiResponse<AssetListResponse[]>>(
    API_ROUTES.compliance.assetReview,
    data
  );
  return res.data;
}

/** The sync state of each discovery source set up for the organization. */
export async function listDiscoverySources() {
  const res = await api.get<ApiResponse<DiscoverySourceResponse[]>>(
    API_ROUTES.compliance.discoverySources
  );
  return res.data;
}

/**
 * Syncs every discovery source now and answers their states. 409
 * `KAZ_STA_029` when every source is already running; 429 `GEN_API_004`
 * with `Retry-After` when every source ran a few minutes ago.
 */
export async function syncDiscovery() {
  const res = await api.post<ApiResponse<DiscoverySourceResponse[]>>(
    API_ROUTES.compliance.discoverySync
  );
  return res.data;
}

// ── Risks ───────────────────────────────────────────────────────────

/** The organization's risks, filtered and sorted on the server; not paged. */
export async function listRisks(params: RiskListParams) {
  const res = await api.get<ApiResponse<RiskListResponse[]>>(API_ROUTES.compliance.risks, {
    params: filterEmptyValues(params) ?? {},
  });
  return res.data;
}

/** One risk with its link ids and version; 404 `KAZ_NOT_026` when it is gone. */
export async function getRisk(riskId: string) {
  const res = await api.get<ApiResponse<RiskDetailResponse>>(
    API_ROUTES.compliance.riskDetail(riskId)
  );
  return res.data;
}

export async function createRisk(data: RiskCreateRequest) {
  const res = await api.post<ApiResponse<RiskDetailResponse>>(API_ROUTES.compliance.risks, data);
  return res.data;
}

/**
 * Replaces the risk's fields and its asset, requirement and vulnerability
 * links in one write. 409 `KAZ_STA_033` when `data.version` is not the stored
 * version; nothing is written then.
 */
export async function updateRisk(riskId: string, data: RiskUpdateRequest) {
  const res = await api.put<ApiResponse<RiskDetailResponse>>(
    API_ROUTES.compliance.riskDetail(riskId),
    data
  );
  return res.data;
}

/**
 * Records a review of the risk, based on the version it was recorded on, and
 * answers the risk with its new review dates and history.
 */
export async function reviewRisk(riskId: string, data: RiskReviewCreateRequest) {
  const res = await api.post<ApiResponse<RiskDetailResponse>>(
    API_ROUTES.compliance.riskReviews(riskId),
    data
  );
  return res.data;
}

/**
 * The risk owner's approval of the risk, based on the version the owner read.
 * Answers the approved risk with its new version and history; 403
 * `KAZ_SEC_015` for anyone but the owner, 409 `KAZ_STA_033` when the risk
 * changed since it was read.
 */
export async function approveRisk(riskId: string, data: RiskApprovalCreateRequest) {
  const res = await api.post<ApiResponse<RiskDetailResponse>>(
    API_ROUTES.compliance.riskApproval(riskId),
    data
  );
  return res.data;
}

export async function deleteRisk(riskId: string): Promise<void> {
  await api.delete(API_ROUTES.compliance.riskDetail(riskId));
}

// ── Policies ────────────────────────────────────────────────────────

/** The organization's policies, without their text, filtered and sorted on the server; not paged. */
export async function listPolicies(params: PolicyListParams) {
  const res = await api.get<ApiResponse<PolicyListResponse[]>>(API_ROUTES.compliance.policies, {
    params: filterEmptyValues(params) ?? {},
  });
  return res.data;
}

/** One policy with its text, controls and version; 404 `KAZ_NOT_030` when it is gone. */
export async function getPolicy(policyId: string) {
  const res = await api.get<ApiResponse<PolicyDetailResponse>>(
    API_ROUTES.compliance.policyDetail(policyId)
  );
  return res.data;
}

export async function createPolicy(data: PolicyCreateRequest) {
  const res = await api.post<ApiResponse<PolicyDetailResponse>>(
    API_ROUTES.compliance.policies,
    data
  );
  return res.data;
}

/**
 * Replaces the policy's fields, text and controls in one write. 409
 * `KAZ_STA_035` when `data.version` is not the stored version; nothing is
 * written then.
 */
export async function updatePolicy(policyId: string, data: PolicyUpdateRequest) {
  const res = await api.put<ApiResponse<PolicyDetailResponse>>(
    API_ROUTES.compliance.policyDetail(policyId),
    data
  );
  return res.data;
}

export async function deletePolicy(policyId: string): Promise<void> {
  await api.delete(API_ROUTES.compliance.policyDetail(policyId));
}

// ── Evidence ────────────────────────────────────────────────────────

/** The organization's evidence, filtered and sorted on the server; not paged. */
export async function listEvidence(params: EvidenceListParams) {
  const res = await api.get<ApiResponse<EvidenceListResponse[]>>(API_ROUTES.compliance.evidence, {
    params: filterEmptyValues(params) ?? {},
  });
  return res.data;
}

/** One evidence item with its control ids and version; 404 `KAZ_NOT_028` when it is gone. */
export async function getEvidence(evidenceId: string) {
  const res = await api.get<ApiResponse<EvidenceDetailResponse>>(
    API_ROUTES.compliance.evidenceDetail(evidenceId)
  );
  return res.data;
}

export async function createEvidence(data: EvidenceCreateRequest) {
  const res = await api.post<ApiResponse<EvidenceDetailResponse>>(
    API_ROUTES.compliance.evidence,
    data
  );
  return res.data;
}

/**
 * Replaces the evidence item's fields and the controls it proves in one
 * write. 409 `KAZ_STA_034` when `data.version` is not the stored version;
 * nothing is written then.
 */
export async function updateEvidence(evidenceId: string, data: EvidenceUpdateRequest) {
  const res = await api.put<ApiResponse<EvidenceDetailResponse>>(
    API_ROUTES.compliance.evidenceDetail(evidenceId),
    data
  );
  return res.data;
}

export async function deleteEvidence(evidenceId: string): Promise<void> {
  await api.delete(API_ROUTES.compliance.evidenceDetail(evidenceId));
}
