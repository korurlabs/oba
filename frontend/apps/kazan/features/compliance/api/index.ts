import { api } from "@/lib/api/client";
import { API_ROUTES } from "@/lib/api-routes";
import { filterEmptyValues } from "@/lib/filter-utils";
import type { ApiResponse } from "@oba/shared/schema";
import type {
  ApplicabilityRequest,
  Asset,
  AssetListParams,
  AssetCreateRequest,
  AssetUpdateRequest,
  Evidence,
  EvidenceControlsRequest,
  EvidenceListParams,
  EvidenceCreateRequest,
  EvidenceUpdateRequest,
  Risk,
  RiskListParams,
  RiskCreateRequest,
  RiskUpdateRequest,
  RiskRequirementsRequest,
  RiskVulnerabilitiesRequest,
  ComplianceFramework,
  ComplianceRequirement,
  FrameworkListParams,
  RequirementListParams,
  Control,
  ControlListParams,
  ControlOutcomeRequest,
  ControlRequest,
  ControlStatusRequest,
  ComplianceScore,
  ComplianceScoreTrendPoint,
} from "../schemas";

export async function getComplianceScore() {
  const res = await api.get<ApiResponse<ComplianceScore>>(API_ROUTES.compliance.current);
  return res.data;
}

export async function getComplianceScoreTrend(days: number) {
  const res = await api.get<ApiResponse<ComplianceScoreTrendPoint[]>>(API_ROUTES.compliance.trend, {
    params: { days },
  });
  return res.data;
}

export async function listControls(params?: ControlListParams) {
  const res = await api.get<ApiResponse<Control[]>>(API_ROUTES.compliance.controls, {
    params: params?.status ? { status: params.status } : undefined,
  });
  return res.data;
}

export async function createControl(data: ControlRequest) {
  const res = await api.post<ApiResponse<Control>>(API_ROUTES.compliance.controls, data);
  return res.data;
}

export async function updateControl(controlId: string, data: ControlRequest) {
  const res = await api.put<ApiResponse<Control>>(
    API_ROUTES.compliance.controlDetail(controlId),
    data
  );
  return res.data;
}

export async function setControlOutcome(controlId: string, data: ControlOutcomeRequest) {
  const res = await api.put<ApiResponse<Control>>(
    API_ROUTES.compliance.controlOutcome(controlId),
    data
  );
  return res.data;
}

export async function setControlStatus(controlId: string, data: ControlStatusRequest) {
  const res = await api.put<ApiResponse<Control>>(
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
  const res = await api.get<ApiResponse<ComplianceFramework[]>>(API_ROUTES.compliance.frameworks, {
    params: filterEmptyValues(params) ?? {},
  });
  return res.data;
}

/** The Statement of Applicability rows of one framework, in the order asked for. */
export async function listRequirements(params: RequirementListParams) {
  const res = await api.get<ApiResponse<ComplianceRequirement[]>>(
    API_ROUTES.compliance.requirements,
    { params: filterEmptyValues(params) ?? {} }
  );
  return res.data;
}

/** Sets whether a requirement applies; the server answers with the recomputed row. */
export async function setRequirementApplicability(
  requirementId: string,
  data: ApplicabilityRequest
) {
  const res = await api.put<ApiResponse<ComplianceRequirement>>(
    API_ROUTES.compliance.requirementApplicability(requirementId),
    data
  );
  return res.data;
}

// ── Assets ──────────────────────────────────────────────────────────

/** The organization's assets, filtered and sorted on the server; not paged. */
export async function listAssets(params: AssetListParams) {
  const res = await api.get<ApiResponse<Asset[]>>(API_ROUTES.compliance.assets, {
    params: filterEmptyValues(params) ?? {},
  });
  return res.data;
}

export async function createAsset(data: AssetCreateRequest) {
  const res = await api.post<ApiResponse<Asset>>(API_ROUTES.compliance.assets, data);
  return res.data;
}

export async function updateAsset(assetId: string, data: AssetUpdateRequest) {
  const res = await api.put<ApiResponse<Asset>>(API_ROUTES.compliance.assetDetail(assetId), data);
  return res.data;
}

export async function deleteAsset(assetId: string): Promise<void> {
  await api.delete(API_ROUTES.compliance.assetDetail(assetId));
}

// ── Risks ───────────────────────────────────────────────────────────

/** The organization's risks, filtered and sorted on the server; not paged. */
export async function listRisks(params: RiskListParams) {
  const res = await api.get<ApiResponse<Risk[]>>(API_ROUTES.compliance.risks, {
    params: filterEmptyValues(params) ?? {},
  });
  return res.data;
}

export async function createRisk(data: RiskCreateRequest) {
  const res = await api.post<ApiResponse<Risk>>(API_ROUTES.compliance.risks, data);
  return res.data;
}

export async function updateRisk(riskId: string, data: RiskUpdateRequest) {
  const res = await api.put<ApiResponse<Risk>>(API_ROUTES.compliance.riskDetail(riskId), data);
  return res.data;
}

/** Replaces the risk's requirement links within one framework; answers with the whole risk. */
export async function setRiskRequirements(riskId: string, data: RiskRequirementsRequest) {
  const res = await api.put<ApiResponse<Risk>>(
    API_ROUTES.compliance.riskRequirements(riskId),
    data
  );
  return res.data;
}

/** Replaces the vulnerabilities that make the risk more likely; answers with the whole risk. */
export async function setRiskVulnerabilities(riskId: string, data: RiskVulnerabilitiesRequest) {
  const res = await api.put<ApiResponse<Risk>>(
    API_ROUTES.compliance.riskVulnerabilities(riskId),
    data
  );
  return res.data;
}

export async function deleteRisk(riskId: string): Promise<void> {
  await api.delete(API_ROUTES.compliance.riskDetail(riskId));
}

// ── Evidence ────────────────────────────────────────────────────────

/** The organization's evidence, filtered and sorted on the server; not paged. */
export async function listEvidence(params: EvidenceListParams) {
  const res = await api.get<ApiResponse<Evidence[]>>(API_ROUTES.compliance.evidence, {
    params: filterEmptyValues(params) ?? {},
  });
  return res.data;
}

export async function createEvidence(data: EvidenceCreateRequest) {
  const res = await api.post<ApiResponse<Evidence>>(API_ROUTES.compliance.evidence, data);
  return res.data;
}

export async function updateEvidence(evidenceId: string, data: EvidenceUpdateRequest) {
  const res = await api.put<ApiResponse<Evidence>>(
    API_ROUTES.compliance.evidenceDetail(evidenceId),
    data
  );
  return res.data;
}

/** Replaces the controls the evidence proves; answers with the whole evidence item. */
export async function setEvidenceControls(evidenceId: string, data: EvidenceControlsRequest) {
  const res = await api.put<ApiResponse<Evidence>>(
    API_ROUTES.compliance.evidenceControls(evidenceId),
    data
  );
  return res.data;
}

export async function deleteEvidence(evidenceId: string): Promise<void> {
  await api.delete(API_ROUTES.compliance.evidenceDetail(evidenceId));
}
