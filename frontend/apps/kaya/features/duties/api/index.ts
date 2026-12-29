import { api } from "@/lib/api/client";
import { API_ROUTES } from "@/lib/api-routes";
import type { ApiResponse } from "@/types/api";

import type {
  DutyDetailResponse,
  DutyListResponse,
  DutyQueryRequest,
  DutyStartRequest,
} from "../schemas";

// Every call needs an organization ADMIN or OWNER (403 ORG_SEC_003) and refuses an agent (403 AGT_SEC_002).

export async function listDuties(params: DutyQueryRequest) {
  const res = await api.get<ApiResponse<DutyListResponse[]>>(API_ROUTES.duties.list, { params });
  return res.data;
}

export async function getDuty(dutyId: string) {
  const res = await api.get<ApiResponse<DutyDetailResponse>>(API_ROUTES.duties.detail(dutyId));
  return res.data;
}

/** Makes the duty ACTIVE with the caller as its approver; 409 KAY_DTY_002 when the version is outdated. */
export async function startDuty(dutyId: string, data: DutyStartRequest) {
  const res = await api.post<ApiResponse<DutyDetailResponse>>(
    API_ROUTES.duties.start(dutyId),
    data
  );
  return res.data;
}

/** Makes the duty STOPPED and cancels its queued or running run. */
export async function stopDuty(dutyId: string) {
  const res = await api.post<ApiResponse<DutyDetailResponse>>(API_ROUTES.duties.stop(dutyId));
  return res.data;
}
