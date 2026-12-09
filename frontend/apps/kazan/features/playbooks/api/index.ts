import { api } from "@/lib/api/client";
import { API_ROUTES } from "@/lib/api-routes";
import { filterEmptyValues } from "@/lib/filter-utils";
import type { ApiResponse } from "@oba/shared/schema";
import type {
  Playbook,
  PlaybookCreateRequest,
  PlaybookListItem,
  PlaybookListParams,
  PlaybookUpdateRequest,
} from "../schemas";

/** Every playbook of the organization, in one answer; empty filters are left out. */
export async function listPlaybooks(params: PlaybookListParams) {
  const res = await api.get<ApiResponse<PlaybookListItem[]>>(API_ROUTES.playbooks.list, {
    params: filterEmptyValues(params) ?? {},
  });
  return res.data;
}

export async function getPlaybook(playbookId: string) {
  const res = await api.get<ApiResponse<Playbook>>(API_ROUTES.playbooks.detail(playbookId));
  return res.data;
}

export async function createPlaybook(data: PlaybookCreateRequest) {
  const res = await api.post<ApiResponse<Playbook>>(API_ROUTES.playbooks.list, data);
  return res.data;
}

export async function updatePlaybook(playbookId: string, data: PlaybookUpdateRequest) {
  const res = await api.put<ApiResponse<Playbook>>(API_ROUTES.playbooks.detail(playbookId), data);
  return res.data;
}

export async function deletePlaybook(playbookId: string): Promise<void> {
  await api.delete(API_ROUTES.playbooks.detail(playbookId));
}
