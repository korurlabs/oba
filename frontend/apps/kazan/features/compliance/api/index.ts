import { api } from "@/lib/api/client";
import { API_ROUTES } from "@/lib/api-routes";
import { filterEmptyValues } from "@/lib/filter-utils";
import type { ApiResponse } from "@oba/shared/schema";
import type {
  ApplicabilityUpdateRequest,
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
  const res = await api.get<ApiResponse<ComplianceScoreTrendPointResponse[]>>(API_ROUTES.compliance.trend, {
    params: { days },
  });
  return res.data;
}

export async function listControls(params?: ControlListParams) {
  const res = await api.get<ApiResponse<ControlListResponse[]>>(API_ROUTES.compliance.controls, {
    params: params?.status ? { status: params.status } : undefined,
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
  const res = await api.get<ApiResponse<FrameworkListResponse[]>>(API_ROUTES.compliance.frameworks, {
    params: filterEmptyValues(params) ?? {},
  });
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
