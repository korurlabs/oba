import { api } from "@/lib/api/client";
import { API_ROUTES } from "@/lib/api-routes";
import { filterEmptyValues } from "@/lib/filter-utils";
import type { ApiResponse } from "@oba/shared/schema";
import type {
  Runbook,
  RunbookCreateRequest,
  RunbookListItem,
  RunbookListParams,
  RunbookUpdateRequest,
} from "../schemas";

/** Every runbook of the organization, in one answer; empty filters are left out. */
export async function listRunbooks(params: RunbookListParams) {
  const res = await api.get<ApiResponse<RunbookListItem[]>>(API_ROUTES.runbooks.list, {
    params: filterEmptyValues(params) ?? {},
  });
  return res.data;
}

export async function getRunbook(runbookId: string) {
  const res = await api.get<ApiResponse<Runbook>>(API_ROUTES.runbooks.detail(runbookId));
  return res.data;
}

export async function createRunbook(data: RunbookCreateRequest) {
  const res = await api.post<ApiResponse<Runbook>>(API_ROUTES.runbooks.list, data);
  return res.data;
}

export async function updateRunbook(runbookId: string, data: RunbookUpdateRequest) {
  const res = await api.put<ApiResponse<Runbook>>(API_ROUTES.runbooks.detail(runbookId), data);
  return res.data;
}

export async function deleteRunbook(runbookId: string): Promise<void> {
  await api.delete(API_ROUTES.runbooks.detail(runbookId));
}
