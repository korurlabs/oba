import { api } from "@/lib/api/client";
import { API_ROUTES } from "@/lib/api-routes";
import type { ApiResponse } from "@oba/shared/schema";
import type {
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
