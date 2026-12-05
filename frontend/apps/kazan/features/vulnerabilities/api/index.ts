import { api } from "@/lib/api/client";
import { API_ROUTES } from "@/lib/api-routes";
import { filterEmptyValues } from "@/lib/filter-utils";
import type { ApiResponse } from "@oba/shared/schema";
import type {
  Vulnerability,
  VulnerabilityListParams,
  VulnerabilityRequest,
  VulnerabilityStatusRequest,
} from "../schemas";

/**
 * One page of the organization's vulnerabilities. Empty filters are left out,
 * and the statuses and severities go as comma-separated lists, which the
 * server binds to its enum lists.
 */
export async function listVulnerabilities(params: VulnerabilityListParams) {
  const filtered = filterEmptyValues(params) ?? {};
  const serialized = Object.fromEntries(
    Object.entries(filtered).map(([key, value]) => [
      key,
      Array.isArray(value) ? value.join(",") : value,
    ])
  );
  const res = await api.get<ApiResponse<Vulnerability[]>>(API_ROUTES.vulnerabilities.list, {
    params: serialized,
  });
  return res.data;
}

export async function getVulnerabilityByKey(key: string) {
  const res = await api.get<ApiResponse<Vulnerability>>(API_ROUTES.vulnerabilities.byKey(key));
  return res.data;
}

export async function createVulnerability(data: VulnerabilityRequest) {
  const res = await api.post<ApiResponse<Vulnerability>>(API_ROUTES.vulnerabilities.list, data);
  return res.data;
}

export async function updateVulnerability(vulnerabilityId: string, data: VulnerabilityRequest) {
  const res = await api.put<ApiResponse<Vulnerability>>(
    API_ROUTES.vulnerabilities.detail(vulnerabilityId),
    data
  );
  return res.data;
}

export async function setVulnerabilityStatus(
  vulnerabilityId: string,
  data: VulnerabilityStatusRequest
) {
  const res = await api.put<ApiResponse<Vulnerability>>(
    API_ROUTES.vulnerabilities.status(vulnerabilityId),
    data
  );
  return res.data;
}

export async function deleteVulnerability(vulnerabilityId: string): Promise<void> {
  await api.delete(API_ROUTES.vulnerabilities.detail(vulnerabilityId));
}
